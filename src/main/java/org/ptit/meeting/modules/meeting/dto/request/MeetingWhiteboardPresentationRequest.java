package org.ptit.meeting.modules.meeting.dto.request;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record MeetingWhiteboardPresentationRequest(
    @NotNull(message = "{validation.meeting.whiteboard.invalid}") Boolean active,
    @Min(value = 0, message = "{validation.meeting.whiteboard.invalid}") long expectedVersion,
    boolean replaceScreenShare
) {
}
