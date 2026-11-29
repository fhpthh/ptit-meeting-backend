package org.ptit.meeting.modules.notification.service;

import lombok.RequiredArgsConstructor;
import org.ptit.meeting.config.ZaloProperties;
import org.ptit.meeting.modules.notification.entity.Notification;
import org.springframework.stereotype.Component;

/**
 * Định dạng và cắt gọn nội dung thông báo trước khi gửi sang Zalo (tuân thủ giới hạn ký tự).
 */
@Component
@RequiredArgsConstructor
public class ZaloMessageFormatter {

  private static final String TRUNCATE_SUFFIX = "...\n(Xem chi tiết trên PTIT Meeting)";

  private final ZaloProperties properties;

  public String format(Notification notification) {
    String title = notification.getTitle() == null ? "" : notification.getTitle().trim();
    String content = notification.getContent() == null ? "" : notification.getContent().trim();
    String full = "[" + title + "]\n\n" + content;

    int maxLength = Math.max(200, properties.getMaxMessageLength());
    if (full.length() <= maxLength) {
      return full;
    }
    int cutLength = Math.max(50, maxLength - TRUNCATE_SUFFIX.length());
    return full.substring(0, cutLength) + TRUNCATE_SUFFIX;
  }
}
