package org.ptit.meeting.modules.auth.service.impl;

import lombok.RequiredArgsConstructor;
import org.ptit.meeting.exception.BusinessException;
import org.ptit.meeting.modules.auth.constant.AuthErrorConstants;
import org.ptit.meeting.modules.auth.constant.enums.AccountType;
import org.ptit.meeting.modules.auth.dto.response.StaffProfileResponse;
import org.ptit.meeting.modules.auth.entity.User;
import org.ptit.meeting.modules.auth.repository.UserRepository;
import org.ptit.meeting.modules.auth.service.StaffProfileService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class StaffProfileServiceImpl implements StaffProfileService {
  private final UserRepository users;

  @Override
  public StaffProfileResponse getOwnProfile(Long userId) {
    User user = users.findById(userId)
        .filter(value -> value.getAccountType() == AccountType.STAFF)
        .orElseThrow(() -> BusinessException.unauthorized(AuthErrorConstants.FORBIDDEN));
    return new StaffProfileResponse(user.getCode(), user.getFullName(), user.getEmail(),
        user.getDepartment(), user.getStatus());
  }
}
