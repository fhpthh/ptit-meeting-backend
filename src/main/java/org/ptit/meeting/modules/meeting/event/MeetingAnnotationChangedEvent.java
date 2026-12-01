package org.ptit.meeting.modules.meeting.event;

import org.ptit.meeting.modules.meeting.dto.response.MeetingAnnotationEventResponse;

public record MeetingAnnotationChangedEvent(
    String providerRoomName, MeetingAnnotationEventResponse payload
) {
}
