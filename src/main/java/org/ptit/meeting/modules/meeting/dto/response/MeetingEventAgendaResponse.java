package org.ptit.meeting.modules.meeting.dto.response;

import java.time.Instant;
import java.util.List;
import org.ptit.meeting.modules.meeting.constant.enums.MeetingRuntimeSessionStatus;

public record MeetingEventAgendaResponse(
    List<Session> content,
    boolean last
) {
  public record Session(
      String roomId,
      String sessionId,
      String name,
      String sessionTitle,
      String description,
      Instant scheduledStartAt,
      Instant scheduledEndAt,
      MeetingRuntimeSessionStatus status
  ) {
  }
}
