package org.ptit.meeting.modules.meeting.dto.response;

import java.util.List;
import java.time.Instant;
import org.ptit.meeting.modules.meeting.constant.enums.MeetingPresentationSource;

public record MeetingWhiteboardResponse(
    String roomId,
    String runtimeSessionId,
    PresentationResponse presentation,
    long epoch,
    long version,
    boolean participantWhiteboardEnabled,
    boolean canDraw,
    boolean canManage,
    List<MeetingAnnotationObjectResponse> objects,
    int activePage,
    int pageCount
) {
  public record PresentationResponse(MeetingPresentationSource source, String presenterSid, long version) { }

  /** Broadcasts deliberately omit user-specific permission flags. */
  public record ChangeResponse(String runtimeSessionId, String type, PresentationResponse presentation,
      long epoch, long version, Boolean participantWhiteboardEnabled, MeetingAnnotationObjectResponse object,
      int activePage, int pageCount) { }

  public record PageResponse(int pageNumber, Instant updatedAt) { }

  /** Read-only room content, available without joining a running meeting. */
  public record SavedResponse(String roomId, long version, int pageCount, int pageNumber,
      List<PageResponse> pages, List<MeetingAnnotationObjectResponse> objects) { }
}
