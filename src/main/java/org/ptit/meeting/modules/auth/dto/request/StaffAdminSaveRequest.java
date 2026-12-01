package org.ptit.meeting.modules.auth.dto.request;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record StaffAdminSaveRequest(
    @NotBlank(message = "{validation.staff-admin.code.required}")
    @Pattern(regexp = "[A-Za-z0-9_-]{1,30}", message = "{validation.staff-admin.code.invalid}")
    String code,

    @NotBlank(message = "{validation.staff-admin.fullname.required}")
    @Size(max = 150, message = "{validation.staff-admin.text.size}")
    String fullName,

    @NotBlank(message = "{validation.staff-admin.email.required}")
    @Email(message = "{validation.staff-admin.email.invalid}")
    @Pattern(regexp = "(?i)[^@\\s]+@ptit\\.edu\\.vn", message = "{validation.staff-admin.email.invalid}")
    @Size(max = 150, message = "{validation.staff-admin.text.size}")
    String email,

    @Size(max = 150, message = "{validation.staff-admin.text.size}")
    String department
) {}
