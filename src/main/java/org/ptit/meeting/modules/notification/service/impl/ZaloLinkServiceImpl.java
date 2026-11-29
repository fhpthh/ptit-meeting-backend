package org.ptit.meeting.modules.notification.service.impl;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ptit.meeting.config.NotificationProperties;
import org.ptit.meeting.config.ZaloProperties;
import org.ptit.meeting.exception.BusinessException;
import org.ptit.meeting.integration.zalo.ZaloGateway;
import org.ptit.meeting.integration.zalo.dto.ZaloIncomingMessage;
import org.ptit.meeting.modules.auth.entity.User;
import org.ptit.meeting.modules.auth.service.UserService;
import org.ptit.meeting.modules.notification.constant.NotificationErrorConstants;
import org.ptit.meeting.modules.notification.dto.response.ZaloLinkCodeResponse;
import org.ptit.meeting.modules.notification.dto.response.ZaloLinkStatusResponse;
import org.ptit.meeting.modules.notification.entity.UserZaloLink;
import org.ptit.meeting.modules.notification.repository.UserZaloLinkRepository;
import org.ptit.meeting.modules.notification.service.ZaloLinkService;
import org.ptit.meeting.utils.MessageUtil;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Cài đặt liên kết Zalo dùng chung cho cả Webhook và Long Polling (DRY).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ZaloLinkServiceImpl implements ZaloLinkService {

  private static final String OTP_KEY_PREFIX = "zalo:link:otp:";
  private static final String CMD_LINK_PREFIX = "/link ";
  private static final String CMD_UNLINK = "/unlink";
  private static final SecureRandom SECURE_RANDOM = new SecureRandom();
  // Lua script đọc + xóa nguyên tử, tương thích mọi phiên bản Redis (kể cả Redis < 6.2 không có GETDEL).
  private static final DefaultRedisScript<String> CONSUME_OTP_SCRIPT = new DefaultRedisScript<>(
      "local v = redis.call('GET', KEYS[1]); if v then redis.call('DEL', KEYS[1]); end; return v",
      String.class
  );

  private final StringRedisTemplate redisTemplate;
  private final UserZaloLinkRepository linkRepository;
  private final UserService userService;
  private final ZaloGateway zaloGateway;
  private final ZaloProperties properties;
  private final NotificationProperties notificationProperties;
  private final MessageUtil messageUtil;

  @Override
  @Transactional(readOnly = true)
  public ZaloLinkStatusResponse getLinkStatus(Long userId) {
    return linkRepository.findByUserIdAndActiveTrue(userId)
        .map(link -> new ZaloLinkStatusResponse(
            properties.isEnabled(),
            true,
            link.getZaloDisplayName(),
            link.getLinkedAt(),
            properties.getBotUrl()
        ))
        .orElseGet(() -> new ZaloLinkStatusResponse(
            properties.isEnabled(),
            false,
            null,
            null,
            properties.getBotUrl()
        ));
  }

  @Override
  public ZaloLinkCodeResponse generateLinkCode(Long userId) {
    if (!properties.isEnabled()) {
      throw BusinessException.invalidInput(NotificationErrorConstants.ZALO_DISABLED);
    }
    // Sinh mã OTP 1 lần lưu Redis kèm TTL để chống replay và CSRF.
    String otp = generateNumericOtp(properties.getOtpLength());
    redisTemplate.opsForValue().set(
        OTP_KEY_PREFIX + otp,
        String.valueOf(userId),
        Duration.ofSeconds(properties.getOtpTtlSeconds())
    );
    log.info("Generated Zalo link OTP for userId={}, ttlSeconds={}",
        userId, properties.getOtpTtlSeconds());
    return new ZaloLinkCodeResponse(
        otp,
        CMD_LINK_PREFIX + otp,
        properties.getOtpTtlSeconds(),
        properties.getBotUrl()
    );
  }

  @Override
  @Transactional
  public void unlinkByUser(Long userId) {
    UserZaloLink link = linkRepository.findByUserIdAndActiveTrue(userId)
        .orElseThrow(() -> BusinessException.notExisted(
            NotificationErrorConstants.ZALO_LINK_NOT_FOUND, userId));
    // Xóa bản ghi liên kết để giải phóng zalo_chat_id cho lần liên kết sau.
    linkRepository.delete(link);
    log.info("Unlinked Zalo account for userId={}", userId);
  }

  @Override
  @Transactional
  public void handleIncomingMessage(ZaloIncomingMessage message) {
    if (message == null || !message.hasTextCommand()) {
      return;
    }
    String text = message.text().trim();
    String lower = text.toLowerCase(Locale.ROOT);

    if (lower.startsWith(CMD_LINK_PREFIX)) {
      String otp = text.substring(CMD_LINK_PREFIX.length()).trim();
      handleLinkCommand(message.chatId(), message.displayName(), otp);
    } else if (lower.equals(CMD_UNLINK)) {
      handleUnlinkCommand(message.chatId());
    } else {
      zaloGateway.sendText(message.chatId(), botMessage("notification.zalo.bot.help"));
    }
  }

  private void handleLinkCommand(String chatId, String displayName, String otp) {
    // Đọc và xóa nguyên tử bằng Lua script để đảm bảo mỗi OTP chỉ dùng đúng 1 lần.
    String userIdRaw = redisTemplate.execute(CONSUME_OTP_SCRIPT, List.of(OTP_KEY_PREFIX + otp));
    if (userIdRaw == null || userIdRaw.isBlank()) {
      zaloGateway.sendText(chatId, botMessage("notification.zalo.bot.link-invalid"));
      return;
    }

    Long userId = Long.parseLong(userIdRaw);
    // Chặn 1 tài khoản Zalo liên kết trùng sang tài khoản PTIT khác.
    Optional<UserZaloLink> existingChatLink = linkRepository.findByZaloChatIdAndActiveTrue(chatId);
    if (existingChatLink.isPresent() && !existingChatLink.get().getUserId().equals(userId)) {
      zaloGateway.sendText(chatId, botMessage("notification.zalo.bot.chat-already-linked"));
      return;
    }

    upsertLink(userId, chatId, displayName);
    User user = userService.getUserById(userId);
    String accountLabel = user.getCode() != null && !user.getCode().isBlank()
        ? user.getFullName() + " - " + user.getCode()
        : user.getFullName();
    zaloGateway.sendText(chatId, botMessage("notification.zalo.bot.link-success", accountLabel));
    log.info("Linked Zalo chatId={} to userId={}", chatId, userId);
  }

  private void handleUnlinkCommand(String chatId) {
    Optional<UserZaloLink> linkOpt = linkRepository.findByZaloChatIdAndActiveTrue(chatId);
    if (linkOpt.isEmpty()) {
      zaloGateway.sendText(chatId, botMessage("notification.zalo.bot.unlink-not-found"));
      return;
    }
    UserZaloLink link = linkOpt.get();
    linkRepository.delete(link);
    zaloGateway.sendText(chatId, botMessage("notification.zalo.bot.unlink-success"));
    log.info("Unlinked Zalo chatId={} from userId={} via bot command", chatId, link.getUserId());
  }

  // Luôn dùng defaultLocale (vi) cho phản hồi Bot vì scheduler/webhook không có Accept-Language của user.
  private String botMessage(String key, Object... args) {
    Locale botLocale = Locale.forLanguageTag(notificationProperties.getDefaultLocale());
    return messageUtil.getMessage(key, botLocale, args);
  }

  private void upsertLink(Long userId, String chatId, String displayName) {
    UserZaloLink link = linkRepository.findByUserId(userId).orElseGet(UserZaloLink::new);
    link.setUserId(userId);
    link.setZaloChatId(chatId);
    link.setZaloDisplayName(displayName);
    link.setActive(true);
    link.setLinkedAt(Instant.now());
    linkRepository.save(link);
  }

  private String generateNumericOtp(int length) {
    int safeLength = Math.max(4, Math.min(length, 10));
    StringBuilder sb = new StringBuilder(safeLength);
    for (int i = 0; i < safeLength; i++) {
      sb.append(SECURE_RANDOM.nextInt(10));
    }
    return sb.toString();
  }
}
