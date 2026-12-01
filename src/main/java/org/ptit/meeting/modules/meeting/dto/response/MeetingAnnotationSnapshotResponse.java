package org.ptit.meeting.modules.meeting.dto.response;

import java.util.List;

public record MeetingAnnotationSnapshotResponse(
    String trackSid, String shareId, long epoch, long version,
    boolean participantAnnotationEnabled, boolean canAnnotate, boolean canManage,
    List<MeetingAnnotationObjectResponse> objects
) {
}
