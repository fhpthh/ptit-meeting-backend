package org.ptit.meeting.modules.auth.dto.response;

import org.ptit.meeting.modules.auth.constant.enums.UserStatus;
import org.ptit.meeting.modules.student.dto.response.StudentAcademicProfileResponse;

public record StudentProfileResponse(
    String code, String fullName, String email, String department,
    UserStatus status, StudentAcademicProfileResponse academicProfile
) {}
