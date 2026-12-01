package org.ptit.meeting.modules.auth.mapper;

import org.ptit.meeting.modules.auth.dto.response.StaffAdminResponse;
import org.ptit.meeting.modules.auth.entity.User;
import org.springframework.stereotype.Component;

@Component
public class StaffAdminMapper {
  public StaffAdminResponse toResponse(User user) {
    return new StaffAdminResponse(user.getId(), user.getCode(), user.getFullName(),
        user.getEmail(), user.getDepartment(), user.getStatus());
  }
}
