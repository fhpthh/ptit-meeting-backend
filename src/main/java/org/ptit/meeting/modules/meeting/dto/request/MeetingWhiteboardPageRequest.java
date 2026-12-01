package org.ptit.meeting.modules.meeting.dto.request;

import jakarta.validation.constraints.Min;

/** A null pageNumber appends a page; an existing number presents that page to the room. */
public record MeetingWhiteboardPageRequest(
    @Min(value = 1, message = "{validation.meeting.annotation.request.invalid}") Integer pageNumber,
    @Min(value = 0, message = "{validation.meeting.annotation.request.invalid}") long expectedVersion
) { }
