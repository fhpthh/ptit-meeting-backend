package org.ptit.meeting.modules.notification.service;

/**
 * Dispatches pending notification deliveries through registered channel adapters.
 */
public interface NotificationDispatchService {

  void dispatchPendingDeliveries(String notificationId);

  // Thử gửi lại các bản ghi FAILED đã đến hạn retry (trả về số bản ghi đã xử lý).
  int retryDueDeliveries(int maxAttempts, int batchSize);
}
