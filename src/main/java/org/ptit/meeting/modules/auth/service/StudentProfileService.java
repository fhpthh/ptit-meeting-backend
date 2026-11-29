package org.ptit.meeting.modules.auth.service;

import org.ptit.meeting.modules.auth.dto.response.StudentProfileResponse;

public interface StudentProfileService {
  StudentProfileResponse getOwnProfile(Long userId);
}
