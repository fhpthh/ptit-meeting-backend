package org.ptit.meeting.modules.notification.scheduler;

import java.time.Duration;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ptit.meeting.config.ZaloProperties;
import org.ptit.meeting.modules.notification.service.NotificationDispatchService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Quét định kỳ các lượt gửi Zalo bị lỗi tạm thời (FAILED) và thử gửi lại theo Exponential Backoff.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class NotificationRetryScheduler {

  private final ZaloProperties properties;
  private final NotificationSchedulerLock schedulerLock;
  private final NotificationDispatchService dispatchService;

  @Scheduled(fixedDelayString = "${application.zalo.retry-scan-interval-ms:60000}")
  public void retryFailedDeliveries() {
    if (!properties.isEnabled()) {
      return;
    }
    // Khóa phân tán Redis tránh nhiều instance cùng retry trùng 1 bản ghi.
    String lockToken = schedulerLock.tryAcquire(
        properties.getRetryLockKey(),
        Duration.ofMillis(properties.getRetryLockTtlMs())
    );
    if (lockToken == null) {
      return;
    }

    try {
      int retried = dispatchService.retryDueDeliveries(
          properties.getMaxRetryAttempts(),
          properties.getRetryBatchSize()
      );
      if (retried > 0) {
        log.info("Retried {} failed notification deliveries", retried);
      }
    } finally {
      schedulerLock.release(properties.getRetryLockKey(), lockToken);
    }
  }
}
