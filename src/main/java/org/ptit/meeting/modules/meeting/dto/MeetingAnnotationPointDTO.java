package org.ptit.meeting.modules.meeting.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;

public record MeetingAnnotationPointDTO(
    @DecimalMin(value = "0", message = "{validation.meeting.annotation.request.invalid}")
    @DecimalMax(value = "1", message = "{validation.meeting.annotation.request.invalid}") double x,
    @DecimalMin(value = "0", message = "{validation.meeting.annotation.request.invalid}")
    @DecimalMax(value = "1", message = "{validation.meeting.annotation.request.invalid}") double y
) {
}
