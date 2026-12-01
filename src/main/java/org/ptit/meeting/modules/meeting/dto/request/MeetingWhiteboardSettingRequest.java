package org.ptit.meeting.modules.meeting.dto.request;

import jakarta.validation.constraints.NotNull;

public record MeetingWhiteboardSettingRequest(
    @NotNull(message = "{validation.meeting.whiteboard.invalid}") Boolean participantWhiteboardEnabled
) {
}
