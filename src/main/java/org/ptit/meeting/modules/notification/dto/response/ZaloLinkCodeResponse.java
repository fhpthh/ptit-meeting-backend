package org.ptit.meeting.modules.notification.dto.response;

/**
 * Phản hồi khi người dùng yêu cầu sinh mã OTP để liên kết Zalo Bot.
 */
public record ZaloLinkCodeResponse(
    String otp,
    String command,
    long expiresInSeconds,
    String botUrl
) {
}
