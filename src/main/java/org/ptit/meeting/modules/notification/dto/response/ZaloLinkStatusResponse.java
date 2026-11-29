package org.ptit.meeting.modules.notification.dto.response;

import java.time.Instant;

/**
 * Trạng thái liên kết tài khoản Zalo của người dùng hiện tại.
 */
public record ZaloLinkStatusResponse(
    boolean enabled,
    boolean linked,
    String zaloDisplayName,
    Instant linkedAt,
    String botUrl
) {
}
