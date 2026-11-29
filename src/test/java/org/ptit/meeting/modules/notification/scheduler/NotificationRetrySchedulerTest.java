package org.ptit.meeting.modules.notification.scheduler;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.ptit.meeting.config.ZaloProperties;
import org.ptit.meeting.modules.notification.service.NotificationDispatchService;

@ExtendWith(MockitoExtension.class)
class NotificationRetrySchedulerTest {

  @Mock
  private NotificationSchedulerLock schedulerLock;
  @Mock
  private NotificationDispatchService dispatchService;

  private ZaloProperties properties;
  private NotificationRetryScheduler scheduler;

  @BeforeEach
  void setUp() {
    properties = new ZaloProperties();
    properties.setEnabled(true);
    scheduler = new NotificationRetryScheduler(properties, schedulerLock, dispatchService);
  }

  @Test
  void retryFailedDeliveries_whenLockAcquired_retriesAndReleasesLock() {
    when(schedulerLock.tryAcquire(eq(properties.getRetryLockKey()), any(Duration.class)))
        .thenReturn("token-1");
    when(dispatchService.retryDueDeliveries(3, 100)).thenReturn(2);

    scheduler.retryFailedDeliveries();

    verify(dispatchService).retryDueDeliveries(3, 100);
    verify(schedulerLock).release(properties.getRetryLockKey(), "token-1");
  }

  @Test
  void retryFailedDeliveries_whenDisabled_doesNothing() {
    properties.setEnabled(false);

    scheduler.retryFailedDeliveries();

    verify(schedulerLock, never()).tryAcquire(any(), any());
    verify(dispatchService, never()).retryDueDeliveries(3, 100);
  }
}
