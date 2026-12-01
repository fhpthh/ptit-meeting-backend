package org.ptit.meeting.modules.auth.dto.response;

import org.ptit.meeting.modules.auth.constant.enums.UserStatus;

public record StaffAdminResponse(
    Long id, String code, String fullName, String email, String department, UserStatus status
) {}
