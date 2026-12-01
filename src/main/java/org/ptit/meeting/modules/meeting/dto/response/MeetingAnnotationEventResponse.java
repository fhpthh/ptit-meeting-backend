package org.ptit.meeting.modules.meeting.dto.response;

public record MeetingAnnotationEventResponse(
    String runtimeSessionId, String trackSid, String shareId, long epoch, long version,
    String type, MeetingAnnotationObjectResponse object, Boolean participantAnnotationEnabled
) {
}
