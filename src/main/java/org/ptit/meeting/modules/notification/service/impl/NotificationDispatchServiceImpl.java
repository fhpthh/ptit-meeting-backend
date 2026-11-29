package org.ptit.meeting.modules.notification.service.impl;

import java.time.Instant;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.ptit.meeting.modules.notification.adapter.ChannelDeliveryResult;
import org.ptit.meeting.modules.notification.adapter.NotificationChannelAdapter;
import org.ptit.meeting.modules.notification.constant.enums.DeliveryChannel;
import org.ptit.meeting.modules.notification.constant.enums.DeliveryStatus;
import org.ptit.meeting.modules.notification.entity.Notification;
import org.ptit.meeting.modules.notification.entity.NotificationDelivery;
import org.ptit.meeting.modules.notification.repository.NotificationDeliveryRepository;
import org.ptit.meeting.modules.notification.repository.NotificationRepository;
import org.ptit.meeting.modules.notification.service.NotificationDispatchService;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Điều phối gửi thông báo qua các Channel Adapter và quản lý lịch retry Exponential Backoff.
 */
@Slf4j
@Service
public class NotificationDispatchServiceImpl implements NotificationDispatchService {

  private final NotificationRepository notificationRepository;
  private final NotificationDeliveryRepository deliveryRepository;
  private final Map<DeliveryChannel, NotificationChannelAdapter> adapters;

  public NotificationDispatchServiceImpl(
      NotificationRepository notificationRepository,
      NotificationDeliveryRepository deliveryRepository,
      List<NotificationChannelAdapter> adapterList
  ) {
    this.notificationRepository = notificationRepository;
    this.deliveryRepository = deliveryRepository;
    Map<DeliveryChannel, NotificationChannelAdapter> map = new EnumMap<>(DeliveryChannel.class);
    for (NotificationChannelAdapter adapter : adapterList) {
      map.put(adapter.channel(), adapter);
    }
    this.adapters = Map.copyOf(map);
  }

  @Override
  @Transactional
  public void dispatchPendingDeliveries(String notificationId) {
    Notification notification = notificationRepository.findByIdAndDeletedFalse(notificationId)
        .orElse(null);
    if (notification == null) {
      return;
    }

    List<NotificationDelivery> pendingDeliveries = deliveryRepository
        .findAllByNotificationIdAndStatus(notificationId, DeliveryStatus.PENDING);
    if (pendingDeliveries.isEmpty()) {
      return;
    }

    for (NotificationDelivery delivery : pendingDeliveries) {
      dispatchSingleDelivery(notification, delivery);
    }
    deliveryRepository.saveAll(pendingDeliveries);
  }

  @Override
  @Transactional
  public int retryDueDeliveries(int maxAttempts, int batchSize) {
    int safeBatch = Math.max(1, Math.min(batchSize, 500));
    List<NotificationDelivery> dueDeliveries = deliveryRepository.findDueForRetry(
        DeliveryStatus.FAILED,
        maxAttempts,
        Instant.now(),
        PageRequest.of(0, safeBatch)
    );
    if (dueDeliveries.isEmpty()) {
      return 0;
    }

    Set<String> notificationIds = dueDeliveries.stream()
        .map(NotificationDelivery::getNotificationId)
        .collect(Collectors.toSet());
    Map<String, Notification> notificationMap = notificationRepository.findAllById(notificationIds)
        .stream()
        .filter(notification -> !notification.isDeleted())
        .collect(Collectors.toMap(Notification::getId, Function.identity()));

    for (NotificationDelivery delivery : dueDeliveries) {
      Notification notification = notificationMap.get(delivery.getNotificationId());
      if (notification == null) {
        // Thông báo đã bị thu hồi -> dừng retry.
        delivery.setStatus(DeliveryStatus.SKIPPED);
        delivery.setNextRetryAt(null);
        delivery.setErrorMessage("NOTIFICATION_DELETED");
        continue;
      }
      dispatchSingleDelivery(notification, delivery);
    }

    deliveryRepository.saveAll(dueDeliveries);
    return dueDeliveries.size();
  }

  // Dùng chung 1 luồng điều phối cho cả gửi lần đầu và retry (DRY).
  private void dispatchSingleDelivery(Notification notification, NotificationDelivery delivery) {
    NotificationChannelAdapter adapter = adapters.get(delivery.getChannel());
    delivery.setAttemptCount(delivery.getAttemptCount() + 1);

    if (adapter == null) {
      delivery.setStatus(DeliveryStatus.SKIPPED);
      delivery.setNextRetryAt(null);
      delivery.setErrorMessage("No channel adapter registered for " + delivery.getChannel());
      return;
    }

    try {
      ChannelDeliveryResult result = adapter.deliver(notification, delivery);
      applyDeliveryResult(delivery, result);
    } catch (Exception ex) {
      log.error("Failed to dispatch notification {} on channel {} for user {}",
          notification.getId(), delivery.getChannel(), delivery.getUserId(), ex);
      delivery.setStatus(DeliveryStatus.FAILED);
      delivery.setErrorCode("DISPATCH_EXCEPTION");
      delivery.setErrorMessage(truncate(ex.getMessage(), 500));
      delivery.setNextRetryAt(calculateNextRetryAt(delivery.getAttemptCount()));
    }
  }

  private void applyDeliveryResult(NotificationDelivery delivery, ChannelDeliveryResult result) {
    delivery.setStatus(result.status());
    delivery.setProviderMessageId(result.providerMessageId());
    delivery.setErrorCode(result.errorCode());
    delivery.setErrorMessage(truncate(result.errorMessage(), 500));
    if (result.status() == DeliveryStatus.SENT) {
      delivery.setSentAt(Instant.now());
      delivery.setNextRetryAt(null);
    } else if (result.status() == DeliveryStatus.FAILED && isRetryableError(result.errorCode())) {
      delivery.setNextRetryAt(calculateNextRetryAt(delivery.getAttemptCount()));
    } else {
      delivery.setNextRetryAt(null);
    }
  }

  // Chỉ retry lỗi tạm thời (quá tải 429, lỗi máy chủ 5xx, hoặc lỗi mạng).
  private boolean isRetryableError(String errorCode) {
    return errorCode != null
        && ("NETWORK_ERROR".equals(errorCode)
            || "HTTP_429".equals(errorCode)
            || errorCode.startsWith("HTTP_5"));
  }

  // Tính thời điểm retry theo Exponential Backoff: 1 phút -> 5 phút -> 15 phút.
  private Instant calculateNextRetryAt(int attemptCount) {
    long delayMinutes = switch (attemptCount) {
      case 1 -> 1L;
      case 2 -> 5L;
      default -> 15L;
    };
    return Instant.now().plusSeconds(delayMinutes * 60L);
  }

  private String truncate(String value, int maxLength) {
    if (value == null || value.length() <= maxLength) {
      return value;
    }
    return value.substring(0, maxLength);
  }
}
