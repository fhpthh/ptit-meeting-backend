package org.ptit.meeting.modules.meeting.service;

import org.ptit.meeting.modules.meeting.dto.request.MeetingAnnotationOperationRequest;
import org.ptit.meeting.modules.meeting.dto.request.MeetingAnnotationSettingRequest;
import org.ptit.meeting.modules.meeting.dto.response.*;

public interface MeetingAnnotationService {
  MeetingAnnotationSnapshotResponse getSnapshot(String sessionId, String trackSid, String shareId, Long version, Long userId);
  MeetingAnnotationEventResponse apply(String sessionId, MeetingAnnotationOperationRequest request, Long userId);
  MeetingAnnotationSettingResponse getSetting(String sessionId, Long userId);
  MeetingAnnotationSettingResponse updateSetting(String sessionId, MeetingAnnotationSettingRequest request, Long userId);
  void clearForPresenter(String sessionId, String participantSid);
  void clearSession(String sessionId);
  void broadcastRoomSetting(String roomId);
}
