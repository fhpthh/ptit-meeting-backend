package org.ptit.meeting.modules.meeting.dto.request;

import jakarta.validation.constraints.NotNull;

public record MeetingAnnotationSettingRequest(
    @NotNull(message = "{validation.meeting.annotation.request.invalid}") Boolean participantAnnotationEnabled
) {
}
