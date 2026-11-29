package org.ptit.meeting.modules.auth.controller;

import lombok.RequiredArgsConstructor;
import org.ptit.meeting.common.constant.StatusCode;
import org.ptit.meeting.common.wrapper.BaseResponse;
import org.ptit.meeting.exception.BusinessException;
import org.ptit.meeting.modules.auth.constant.AuthErrorConstants;
import org.ptit.meeting.modules.auth.dto.response.StaffProfileResponse;
import org.ptit.meeting.modules.auth.security.CustomUserDetails;
import org.ptit.meeting.modules.auth.service.StaffProfileService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
@RequestMapping("/api/v1/staff/profile")
public class StaffProfileController {
  private final StaffProfileService service;

  @GetMapping
  public BaseResponse<StaffProfileResponse> getOwnProfile(
      @AuthenticationPrincipal CustomUserDetails currentUser) {
    if (currentUser == null) {
      throw new BusinessException(StatusCode.AUTHENTICATION_FAILED, AuthErrorConstants.UNAUTHORIZED);
    }
    return BaseResponse.success(service.getOwnProfile(currentUser.getUserId()));
  }
}
