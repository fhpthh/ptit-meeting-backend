package org.ptit.meeting.modules.notification.adapter;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ptit.meeting.integration.zalo.ZaloGateway;
import org.ptit.meeting.integration.zalo.dto.ZaloSendResult;
import org.ptit.meeting.modules.notification.constant.enums.DeliveryChannel;
import org.ptit.meeting.modules.notification.constant.enums.NotificationType;
import org.ptit.meeting.modules.notification.entity.Notification;
import org.ptit.meeting.modules.notification.entity.NotificationDelivery;
import org.ptit.meeting.modules.notification.entity.NotificationPreference;
import org.ptit.meeting.modules.notification.entity.UserZaloLink;
import org.ptit.meeting.modules.notification.repository.NotificationPreferenceRepository;
import org.ptit.meeting.modules.notification.repository.UserZaloLinkRepository;
import org.ptit.meeting.modules.notification.service.ZaloMessageFormatter;
import org.springframework.stereotype.Component;

/**
 * Kênh gửi thông báo qua Zalo Bot (cắm vào NotificationDispatchService theo Strategy/OCP).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ZaloChannelAdapter implements NotificationChannelAdapter {

  private final NotificationPreferenceRepository preferenceRepository;
  private final UserZaloLinkRepository zaloLinkRepository;
  private final ZaloMessageFormatter messageFormatter;
  private final ZaloGateway zaloGateway;

  @Override
  public DeliveryChannel channel() {
    return DeliveryChannel.ZALO;
  }

  @Override
  public ChannelDeliveryResult deliver(Notification notification, NotificationDelivery delivery) {
    if (!isAllowedByPreference(delivery.getUserId(), notification.getType())) {
      return ChannelDeliveryResult.skipped("USER_PREFERENCE_DISABLED");
    }

    UserZaloLink link = zaloLinkRepository
        .findByUserIdAndActiveTrue(delivery.getUserId())
        .orElse(null);
    if (link == null) {
      return ChannelDeliveryResult.skipped("ZALO_NOT_LINKED");
    }

    delivery.setDestination(link.getZaloChatId());
    String messageText = messageFormatter.format(notification);
    ZaloSendResult result = zaloGateway.sendText(link.getZaloChatId(), messageText);

    if (result.success()) {
      return ChannelDeliveryResult.sent(result.providerMessageId());
    }
    // Nếu người dùng đã chặn bot (HTTP 403), tự động tắt liên kết để ngừng gửi lặp.
    if (!result.retryable() && "HTTP_403".equals(result.errorCode())) {
      link.setActive(false);
      zaloLinkRepository.save(link);
      log.warn("Disabled Zalo link for userId={} due to HTTP_403", delivery.getUserId());
    }
    return ChannelDeliveryResult.failed(result.errorCode(), result.errorMessage());
  }

  private boolean isAllowedByPreference(Long userId, NotificationType type) {
    NotificationPreference pref = preferenceRepository.findByUserId(userId).orElse(null);
    if (pref == null || !pref.isZaloEnabled()) {
      return false;
    }
    if (type == NotificationType.PGV_ANNOUNCEMENT) {
      return pref.isReceivePgvViaZalo();
    }
    if (type == NotificationType.LECTURER_ANNOUNCEMENT) {
      return pref.isReceiveLecturerViaZalo();
    }
    return true;
  }
}
