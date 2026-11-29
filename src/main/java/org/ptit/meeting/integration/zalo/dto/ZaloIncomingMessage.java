package org.ptit.meeting.integration.zalo.dto;

/**
 * Mô hình tin nhắn đến đã chuẩn hóa, dùng chung cho cả Webhook và Long Polling (DRY).
 */
public record ZaloIncomingMessage(
    String updateId,
    String chatId,
    String displayName,
    String text
) {

  // Kiểm tra tin nhắn có đủ thông tin phòng chat và nội dung lệnh hay không.
  public boolean hasTextCommand() {
    return chatId != null && !chatId.isBlank() && text != null && !text.isBlank();
  }
}
