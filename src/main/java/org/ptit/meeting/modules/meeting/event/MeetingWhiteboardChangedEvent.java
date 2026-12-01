package org.ptit.meeting.modules.meeting.event;

import org.ptit.meeting.modules.meeting.dto.response.MeetingWhiteboardResponse.ChangeResponse;

public record MeetingWhiteboardChangedEvent(String providerRoomName, ChangeResponse payload) {
}
