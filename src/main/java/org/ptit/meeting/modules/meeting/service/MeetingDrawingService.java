package org.ptit.meeting.modules.meeting.service;

import java.util.List;
import org.ptit.meeting.integration.livekit.dto.LiveKitParticipantSnapshot;
import org.ptit.meeting.modules.meeting.constant.enums.MeetingRole;
import org.ptit.meeting.modules.meeting.dto.request.MeetingDrawingOperationRequest;
import org.ptit.meeting.modules.meeting.dto.response.MeetingAnnotationObjectResponse;
import org.ptit.meeting.modules.meeting.entity.MeetingRoomSetting;
import org.ptit.meeting.modules.meeting.entity.MeetingSession;

/** Shared rules for transient screen annotations and persistent whiteboard objects. */
public interface MeetingDrawingService {
  int MAX_OBJECTS = 500;
  int MAX_PACKET_BYTES = 12_000;

  Access requireAccess(String sessionId, Long userId);
  void validateOperation(Surface surface, MeetingDrawingOperationRequest request);
  void rateLimit(Surface surface, String sessionId, Long userId);
  MeetingAnnotationObjectResponse change(Surface surface, MeetingDrawingOperationRequest request,
      MeetingAnnotationObjectResponse previous, long order, Long userId, boolean canManage);
  String encode(Surface surface, Object value);
  <T> T decode(Surface surface, String value, Class<T> type);
  void checkPacket(Surface surface, Object value);

  static boolean canManage(MeetingRole role) {
    return role == MeetingRole.OWNER || role == MeetingRole.HOST;
  }

  static boolean canDraw(MeetingRole role, boolean participantEnabled) {
    return canManage(role) || role == MeetingRole.PARTICIPANT && participantEnabled;
  }

  enum Surface { ANNOTATION, WHITEBOARD }

  record Access(MeetingSession session, MeetingRole role, MeetingRoomSetting setting,
      List<LiveKitParticipantSnapshot> participants) { }
}
