package org.ptit.meeting.modules.auth.dto.request;

import jakarta.validation.constraints.Size;
import lombok.Getter;
import lombok.Setter;
import org.ptit.meeting.common.dto.request.PageRequestDTO;
import org.ptit.meeting.modules.auth.constant.enums.UserStatus;

@Getter
@Setter
public class StaffAdminSearchRequest extends PageRequestDTO {
  @Size(max = 150, message = "{validation.staff-admin.text.size}")
  private String keyword;

  private UserStatus status;
}
