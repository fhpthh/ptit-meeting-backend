package org.ptit.meeting.modules.auth.service.impl;

import lombok.RequiredArgsConstructor;
import org.ptit.meeting.exception.BusinessException;
import org.ptit.meeting.modules.auth.constant.AuthErrorConstants;
import org.ptit.meeting.modules.auth.constant.enums.AccountType;
import org.ptit.meeting.modules.auth.dto.response.LecturerProfileResponse;
import org.ptit.meeting.modules.auth.entity.User;
import org.ptit.meeting.modules.auth.repository.UserRepository;
import org.ptit.meeting.modules.auth.service.LecturerProfileService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class LecturerProfileServiceImpl implements LecturerProfileService {
  private final UserRepository users;

  @Override
  public LecturerProfileResponse getOwnProfile(Long userId) {
    User user = users.findById(userId)
        .filter(value -> value.getAccountType() == AccountType.LECTURER)
        .orElseThrow(() -> BusinessException.notExisted(AuthErrorConstants.LECTURER_NOT_FOUND));
    return new LecturerProfileResponse(user.getCode(), user.getFullName(), user.getEmail(),
        user.getDepartment(), user.getStatus());
  }
}
