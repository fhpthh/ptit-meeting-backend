package org.ptit.meeting.modules.meeting.mapper;

import org.ptit.meeting.modules.meeting.dto.response.MeetingEventAgendaResponse;
import org.ptit.meeting.modules.meeting.dto.response.MeetingRuntimeSessionResponse;
import org.ptit.meeting.modules.meeting.entity.MeetingSession;
import org.springframework.stereotype.Component;

@Component
public class MeetingRuntimeSessionMapper {
  public MeetingEventAgendaResponse.Session toEventAgendaItem(MeetingSession session) {
    return new MeetingEventAgendaResponse.Session(
        session.getMeetingRoomId(),
        session.getPublicId(),
        session.getRoom().getName(),
        session.getTitle(),
        session.getRoom().getDescription(),
        session.getScheduledStartAt(),
        session.getScheduledEndAt(),
        session.getRuntimeStatus()
    );
  }

  public MeetingRuntimeSessionResponse toResponse(MeetingSession runtimeSession) {
    return new MeetingRuntimeSessionResponse(
        runtimeSession.getPublicId(),
        runtimeSession.getMeetingRoomId(),
        runtimeSession.getTitle(),
        runtimeSession.getScheduleOccurrenceId(),
        runtimeSession.getScheduledStartAt(),
        runtimeSession.getScheduledEndAt(),
        runtimeSession.getActualStartAt(),
        runtimeSession.getActualEndAt(),
        runtimeSession.getRuntimeStatus(),
        runtimeSession.getCreatedByUserId(),
        runtimeSession.getCreatedAtInstant(),
        runtimeSession.getUpdatedAtInstant()
    );
  }
}
