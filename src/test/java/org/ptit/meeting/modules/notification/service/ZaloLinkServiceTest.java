package org.ptit.meeting.modules.notification.service;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ptit.meeting.config.NotificationProperties;
import org.ptit.meeting.config.ZaloProperties;
import org.ptit.meeting.exception.BusinessException;
import org.ptit.meeting.integration.zalo.ZaloGateway;
import org.ptit.meeting.integration.zalo.dto.ZaloIncomingMessage;
import org.ptit.meeting.modules.auth.entity.User;
import org.ptit.meeting.modules.auth.service.UserService;
import org.ptit.meeting.modules.notification.constant.NotificationErrorConstants;
import org.ptit.meeting.modules.notification.dto.response.ZaloLinkCodeResponse;
import org.ptit.meeting.modules.notification.entity.UserZaloLink;
import org.ptit.meeting.modules.notification.repository.UserZaloLinkRepository;
import org.ptit.meeting.modules.notification.service.impl.ZaloLinkServiceImpl;
import org.ptit.meeting.utils.MessageUtil;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

@ExtendWith(MockitoExtension.class)
class ZaloLinkServiceTest {

  @Mock
  private StringRedisTemplate redisTemplate;
  @Mock
  private ValueOperations<String, String> valueOperations;
  @Mock
  private UserZaloLinkRepository linkRepository;
  @Mock
  private UserService userService;
  @Mock
  private ZaloGateway zaloGateway;
  @Mock
  private MessageUtil messageUtil;

  private ZaloProperties properties;
  private ZaloLinkServiceImpl zaloLinkService;

  @BeforeEach
  void setUp() {
    properties = new ZaloProperties();
    properties.setEnabled(true);
    properties.setBotUrl("https://zalo.me/ptit-bot");
    zaloLinkService = new ZaloLinkServiceImpl(
        redisTemplate,
        linkRepository,
        userService,
        zaloGateway,
        properties,
        new NotificationProperties(),
        messageUtil
    );
  }

  @Test
  void generateLinkCode_whenEnabled_storesOtpInRedisAndReturnsCommand() {
    when(redisTemplate.opsForValue()).thenReturn(valueOperations);

    ZaloLinkCodeResponse response = zaloLinkService.generateLinkCode(42L);

    assertEquals(6, response.otp().length());
    assertEquals("/link " + response.otp(), response.command());
    assertEquals("https://zalo.me/ptit-bot", response.botUrl());
    verify(valueOperations).set(
        eq("zalo:link:otp:" + response.otp()),
        eq("42"),
        eq(Duration.ofSeconds(300))
    );
  }

  @Test
  void generateLinkCode_whenDisabled_throwsBusinessException() {
    properties.setEnabled(false);

    BusinessException ex = assertThrows(
        BusinessException.class,
        () -> zaloLinkService.generateLinkCode(42L)
    );
    assertEquals(NotificationErrorConstants.ZALO_DISABLED, ex.getStrCode());
  }

  @Test
  void handleIncomingMessage_whenValidLinkOtp_savesLinkAndRepliesSuccess() {
    when(redisTemplate.execute(any(), eq(List.of("zalo:link:otp:123456")))).thenReturn("42");
    when(linkRepository.findByZaloChatIdAndActiveTrue("chat-99")).thenReturn(Optional.empty());
    when(linkRepository.findByUserId(42L)).thenReturn(Optional.empty());
    User user = User.builder().fullName("Nguyen Van A").code("B22DCCN001").build();
    user.setId(42L);
    when(userService.getUserById(42L)).thenReturn(user);
    when(messageUtil.getMessage(
        eq("notification.zalo.bot.link-success"),
        eq(Locale.forLanguageTag("vi")),
        eq("Nguyen Van A - B22DCCN001")
    )).thenReturn("Linked OK");

    zaloLinkService.handleIncomingMessage(
        new ZaloIncomingMessage("m1", "chat-99", "Van A", "/link 123456")
    );

    ArgumentCaptor<UserZaloLink> captor = ArgumentCaptor.forClass(UserZaloLink.class);
    verify(linkRepository).save(captor.capture());
    assertEquals(42L, captor.getValue().getUserId());
    assertEquals("chat-99", captor.getValue().getZaloChatId());
    assertTrue(captor.getValue().isActive());
    verify(zaloGateway).sendText("chat-99", "Linked OK");
  }

  @Test
  void handleIncomingMessage_whenChatAlreadyLinkedToAnotherUser_blocksDuplicateBind() {
    when(redisTemplate.execute(any(), eq(List.of("zalo:link:otp:123456")))).thenReturn("42");
    UserZaloLink other = UserZaloLink.builder()
        .userId(99L)
        .zaloChatId("chat-99")
        .active(true)
        .linkedAt(Instant.now())
        .build();
    when(linkRepository.findByZaloChatIdAndActiveTrue("chat-99")).thenReturn(Optional.of(other));
    when(messageUtil.getMessage(
        eq("notification.zalo.bot.chat-already-linked"),
        eq(Locale.forLanguageTag("vi"))
    )).thenReturn("Already linked");

    zaloLinkService.handleIncomingMessage(
        new ZaloIncomingMessage("m2", "chat-99", "Van A", "/link 123456")
    );

    verify(linkRepository, never()).save(any());
    verify(zaloGateway).sendText("chat-99", "Already linked");
  }

  @Test
  void handleIncomingMessage_whenUnlinkCommand_deletesLinkAndReplies() {
    UserZaloLink existing = UserZaloLink.builder()
        .userId(42L)
        .zaloChatId("chat-99")
        .active(true)
        .linkedAt(Instant.now())
        .build();
    when(linkRepository.findByZaloChatIdAndActiveTrue("chat-99")).thenReturn(Optional.of(existing));
    when(messageUtil.getMessage(
        eq("notification.zalo.bot.unlink-success"),
        eq(Locale.forLanguageTag("vi"))
    )).thenReturn("Unlinked OK");

    zaloLinkService.handleIncomingMessage(
        new ZaloIncomingMessage("m3", "chat-99", "Van A", "/unlink")
    );

    verify(linkRepository).delete(existing);
    verify(zaloGateway).sendText("chat-99", "Unlinked OK");
    assertFalse(zaloLinkService.getLinkStatus(42L).linked());
  }
}
