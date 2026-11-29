package org.ptit.meeting.modules.notification.adapter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ptit.meeting.config.ZaloProperties;
import org.ptit.meeting.integration.zalo.ZaloGateway;
import org.ptit.meeting.integration.zalo.dto.ZaloSendResult;
import org.ptit.meeting.modules.notification.constant.enums.DeliveryChannel;
import org.ptit.meeting.modules.notification.constant.enums.DeliveryStatus;
import org.ptit.meeting.modules.notification.constant.enums.NotificationType;
import org.ptit.meeting.modules.notification.entity.Notification;
import org.ptit.meeting.modules.notification.entity.NotificationDelivery;
import org.ptit.meeting.modules.notification.entity.NotificationPreference;
import org.ptit.meeting.modules.notification.entity.UserZaloLink;
import org.ptit.meeting.modules.notification.repository.NotificationPreferenceRepository;
import org.ptit.meeting.modules.notification.repository.UserZaloLinkRepository;
import org.ptit.meeting.modules.notification.service.ZaloMessageFormatter;

@ExtendWith(MockitoExtension.class)
class ZaloChannelAdapterTest {

  @Mock
  private NotificationPreferenceRepository preferenceRepository;
  @Mock
  private UserZaloLinkRepository zaloLinkRepository;
  @Mock
  private ZaloGateway zaloGateway;

  private ZaloChannelAdapter adapter;

  @BeforeEach
  void setUp() {
    adapter = new ZaloChannelAdapter(
        preferenceRepository,
        zaloLinkRepository,
        new ZaloMessageFormatter(new ZaloProperties()),
        zaloGateway
    );
  }

  @Test
  void deliver_whenPreferenceDisabled_returnsSkipped() {
    NotificationPreference pref = NotificationPreference.builder()
        .userId(10L)
        .zaloEnabled(false)
        .build();
    when(preferenceRepository.findByUserId(10L)).thenReturn(Optional.of(pref));

    ChannelDeliveryResult result = adapter.deliver(sampleNotification(), sampleDelivery(10L));

    assertEquals(DeliveryStatus.SKIPPED, result.status());
    verify(zaloGateway, never()).sendText(anyString(), anyString());
  }

  @Test
  void deliver_whenLinkedAndAllowed_sendsMessageAndReturnsSent() {
    NotificationPreference pref = NotificationPreference.builder()
        .userId(10L)
        .zaloEnabled(true)
        .receivePgvViaZalo(true)
        .build();
    UserZaloLink link = UserZaloLink.builder()
        .userId(10L)
        .zaloChatId("chat-10")
        .active(true)
        .linkedAt(Instant.now())
        .build();
    when(preferenceRepository.findByUserId(10L)).thenReturn(Optional.of(pref));
    when(zaloLinkRepository.findByUserIdAndActiveTrue(10L)).thenReturn(Optional.of(link));
    when(zaloGateway.sendText(anyString(), anyString())).thenReturn(ZaloSendResult.ok("zalo-msg-1"));

    NotificationDelivery delivery = sampleDelivery(10L);
    ChannelDeliveryResult result = adapter.deliver(sampleNotification(), delivery);

    assertEquals(DeliveryStatus.SENT, result.status());
    assertEquals("zalo-msg-1", result.providerMessageId());
    assertEquals("chat-10", delivery.getDestination());
  }

  @Test
  void deliver_whenHttp403Blocked_disablesUserLinkAndReturnsFailed() {
    NotificationPreference pref = NotificationPreference.builder()
        .userId(10L)
        .zaloEnabled(true)
        .receivePgvViaZalo(true)
        .build();
    UserZaloLink link = UserZaloLink.builder()
        .userId(10L)
        .zaloChatId("chat-10")
        .active(true)
        .linkedAt(Instant.now())
        .build();
    when(preferenceRepository.findByUserId(10L)).thenReturn(Optional.of(pref));
    when(zaloLinkRepository.findByUserIdAndActiveTrue(10L)).thenReturn(Optional.of(link));
    when(zaloGateway.sendText(anyString(), anyString()))
        .thenReturn(ZaloSendResult.fail(false, "HTTP_403", "User blocked bot"));

    ChannelDeliveryResult result = adapter.deliver(sampleNotification(), sampleDelivery(10L));

    assertEquals(DeliveryStatus.FAILED, result.status());
    assertFalse(link.isActive());
    verify(zaloLinkRepository).save(link);
  }

  private Notification sampleNotification() {
    return Notification.builder()
        .type(NotificationType.PGV_ANNOUNCEMENT)
        .title("Thong bao lich hoc")
        .content("Noi dung chi tiet")
        .build();
  }

  private NotificationDelivery sampleDelivery(Long userId) {
    return NotificationDelivery.builder()
        .notificationId("noti-1")
        .userId(userId)
        .channel(DeliveryChannel.ZALO)
        .build();
  }
}
