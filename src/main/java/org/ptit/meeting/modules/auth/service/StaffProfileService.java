package org.ptit.meeting.modules.auth.service;

import org.ptit.meeting.modules.auth.dto.response.StaffProfileResponse;

public interface StaffProfileService {
  StaffProfileResponse getOwnProfile(Long userId);
}
