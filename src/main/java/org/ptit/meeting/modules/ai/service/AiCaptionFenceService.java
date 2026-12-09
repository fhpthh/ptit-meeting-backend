package org.ptit.meeting.modules.ai.service;

import lombok.RequiredArgsConstructor;
import org.ptit.meeting.modules.ai.constant.enums.AiRealtimeStatus;
import org.ptit.meeting.modules.ai.dto.request.AiFinalCaptionRequest;
import org.ptit.meeting.modules.ai.repository.AiRealtimeSessionRepository;
import org.ptit.meeting.modules.meeting.repository.MeetingRuntimeSessionRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
public class AiCaptionFenceService {
  private final AiRealtimeSessionRepository sessions;
  private final MeetingRuntimeSessionRepository meetings;

  /** Uses the same row lock as stop/restart; callers retain it until ingest commits. */
  @Transactional
  public void requireCurrent(AiFinalCaptionRequest payload) {
    var session = sessions.findForUpdate(payload.sessionId())
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Unknown AI session"));
    var meeting = meetings.findByPublicId(payload.sessionId())
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Unknown meeting session"));
    if (payload.enableEpoch() == null || payload.enableEpoch() != session.getEnableEpoch()
        || (session.getStatus() != AiRealtimeStatus.ACTIVE
            && session.getStatus() != AiRealtimeStatus.STARTING
            && session.getStatus() != AiRealtimeStatus.STOPPING)
        || payload.streamId() == null
        || !payload.streamId().endsWith(":enable-" + payload.enableEpoch())
        || !java.util.Objects.equals(payload.roomId(), meeting.getMeetingRoomId())
        || !java.util.Objects.equals(payload.speakerId(), session.getRequestedByUserId().toString())
        || !java.util.Objects.equals(payload.participantId(), "user-" + session.getRequestedByUserId())) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, "Stale or mismatched AI session");
    }
  }
}
