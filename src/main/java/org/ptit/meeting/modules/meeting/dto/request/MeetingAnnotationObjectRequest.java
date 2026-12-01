package org.ptit.meeting.modules.meeting.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.List;
import org.ptit.meeting.modules.meeting.constant.enums.MeetingAnnotationTool;
import org.ptit.meeting.modules.meeting.dto.MeetingAnnotationPointDTO;

public record MeetingAnnotationObjectRequest(
    @NotNull(message = "{validation.meeting.annotation.request.invalid}") MeetingAnnotationTool tool,
    @NotNull(message = "{validation.meeting.annotation.request.invalid}")
    @Pattern(regexp = "^#[0-9a-fA-F]{6}$", message = "{validation.meeting.annotation.request.invalid}") String color,
    @Min(value = 1, message = "{validation.meeting.annotation.request.invalid}")
    @Max(value = 12, message = "{validation.meeting.annotation.request.invalid}") int width,
    @NotNull(message = "{validation.meeting.annotation.request.invalid}")
    @Size(min = 1, max = 256, message = "{validation.meeting.annotation.request.invalid}")
    List<@NotNull(message = "{validation.meeting.annotation.request.invalid}") @Valid MeetingAnnotationPointDTO> points,
    @Size(max = 500, message = "{validation.meeting.annotation.request.invalid}") String text,
    @Size(max = 128, message = "{validation.meeting.annotation.request.invalid}")
    List<@NotNull(message = "{validation.meeting.annotation.request.invalid}") Integer> breaks
) {
}
