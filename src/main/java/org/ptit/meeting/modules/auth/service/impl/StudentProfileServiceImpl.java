package org.ptit.meeting.modules.auth.service.impl;

import lombok.RequiredArgsConstructor;
import org.ptit.meeting.exception.BusinessException;
import org.ptit.meeting.modules.auth.constant.AuthErrorConstants;
import org.ptit.meeting.modules.auth.constant.enums.AccountType;
import org.ptit.meeting.modules.auth.dto.response.StudentProfileResponse;
import org.ptit.meeting.modules.auth.entity.User;
import org.ptit.meeting.modules.auth.repository.UserRepository;
import org.ptit.meeting.modules.auth.service.StudentProfileService;
import org.ptit.meeting.modules.student.service.StudentAcademicProfileService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class StudentProfileServiceImpl implements StudentProfileService {
  private final UserRepository users;
  private final StudentAcademicProfileService academicProfiles;

  @Override
  public StudentProfileResponse getOwnProfile(Long userId) {
    User user = users.findById(userId)
        .filter(value -> value.getAccountType() == AccountType.STUDENT)
        .orElseThrow(() -> BusinessException.notExisted(AuthErrorConstants.STUDENT_NOT_FOUND));
    return new StudentProfileResponse(user.getCode(), user.getFullName(), user.getEmail(),
        user.getDepartment(), user.getStatus(), academicProfiles.findByUserId(userId));
  }
}
