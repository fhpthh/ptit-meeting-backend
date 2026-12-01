package org.ptit.meeting.modules.meeting.service;

import org.ptit.meeting.modules.meeting.dto.request.MeetingDrawingOperationRequest;
import org.ptit.meeting.modules.meeting.dto.request.MeetingWhiteboardPresentationRequest;
import org.ptit.meeting.modules.meeting.dto.request.MeetingWhiteboardSettingRequest;
import org.ptit.meeting.modules.meeting.dto.request.MeetingWhiteboardPageRequest;
import org.ptit.meeting.modules.meeting.dto.response.MeetingWhiteboardResponse;
import org.ptit.meeting.modules.meeting.dto.response.MeetingWhiteboardResponse.ChangeResponse;
import org.ptit.meeting.modules.meeting.entity.MeetingSession;

public interface MeetingWhiteboardService {
  MeetingWhiteboardResponse getSnapshot(String sessionId, Long version, Long userId);
  ChangeResponse apply(String sessionId, MeetingDrawingOperationRequest request, Long userId);
  MeetingWhiteboardResponse present(String sessionId, MeetingWhiteboardPresentationRequest request, Long userId);
  MeetingWhiteboardResponse updateSetting(String sessionId, MeetingWhiteboardSettingRequest request, Long userId);
  MeetingWhiteboardResponse changePage(String sessionId, MeetingWhiteboardPageRequest request, Long userId);
  MeetingWhiteboardResponse.SavedResponse getSaved(String roomId, int pageNumber, Long userId);
  void screenShareAcquired(MeetingSession session, String participantSid);
  void screenShareReleased(String sessionId, String participantSid);
  void reconcileScreenShare(MeetingSession session, String participantSid);
  void broadcastRoomSetting(String roomId);
}
