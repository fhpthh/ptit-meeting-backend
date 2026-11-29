package org.ptit.meeting.modules.auth.service;

import org.ptit.meeting.modules.auth.dto.response.LecturerProfileResponse;

public interface LecturerProfileService {
  LecturerProfileResponse getOwnProfile(Long userId);
}
