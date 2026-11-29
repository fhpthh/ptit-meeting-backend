package org.ptit.meeting.integration.zalo.dto;

/**
 * Kết quả chuẩn hóa sau khi gọi API gửi tin nhắn Zalo (tách biệt nghiệp vụ khỏi mã HTTP thô).
 */
public record ZaloSendResult(
    boolean success,
    String providerMessageId,
    boolean retryable,
    String errorCode,
    String errorMessage
) {

  public static ZaloSendResult ok(String providerMessageId) {
    return new ZaloSendResult(true, providerMessageId, false, null, null);
  }

  public static ZaloSendResult fail(boolean retryable, String errorCode, String errorMessage) {
    return new ZaloSendResult(false, null, retryable, errorCode, errorMessage);
  }
}
