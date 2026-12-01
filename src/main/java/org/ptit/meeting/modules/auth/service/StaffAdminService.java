package org.ptit.meeting.modules.auth.service;

import org.ptit.meeting.common.dto.response.PageResponseDTO;
import org.ptit.meeting.modules.auth.constant.enums.UserStatus;
import org.ptit.meeting.modules.auth.dto.request.StaffAdminSaveRequest;
import org.ptit.meeting.modules.auth.dto.request.StaffAdminSearchRequest;
import org.ptit.meeting.modules.auth.dto.response.StaffAdminResponse;

public interface StaffAdminService {
  PageResponseDTO<StaffAdminResponse> search(StaffAdminSearchRequest request);
  StaffAdminResponse get(Long id);
  StaffAdminResponse create(StaffAdminSaveRequest request);
  StaffAdminResponse update(Long id, StaffAdminSaveRequest request);
  StaffAdminResponse changeStatus(Long id, UserStatus status);
  void delete(Long id);
}
