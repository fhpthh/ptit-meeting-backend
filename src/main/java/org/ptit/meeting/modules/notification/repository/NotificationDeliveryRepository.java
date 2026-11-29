package org.ptit.meeting.modules.notification.repository;

import java.time.Instant;
import java.util.List;
import org.ptit.meeting.modules.notification.constant.enums.DeliveryStatus;
import org.ptit.meeting.modules.notification.entity.NotificationDelivery;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface NotificationDeliveryRepository extends JpaRepository<NotificationDelivery, String> {

  List<NotificationDelivery> findAllByNotificationIdAndStatus(
      String notificationId,
      DeliveryStatus status
  );

  // Truy vấn các bản ghi gửi lỗi còn lượt retry và đã đến thời điểm thử lại.
  @Query("""
      SELECT d FROM NotificationDelivery d
      WHERE d.status = :status
        AND d.attemptCount < :maxAttempts
        AND d.nextRetryAt IS NOT NULL
        AND d.nextRetryAt <= :now
      ORDER BY d.nextRetryAt ASC
      """)
  List<NotificationDelivery> findDueForRetry(
      @Param("status") DeliveryStatus status,
      @Param("maxAttempts") int maxAttempts,
      @Param("now") Instant now,
      Pageable pageable
  );
}
