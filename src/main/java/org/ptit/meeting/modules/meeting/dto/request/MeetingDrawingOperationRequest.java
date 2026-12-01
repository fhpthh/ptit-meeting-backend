package org.ptit.meeting.modules.meeting.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;
import org.ptit.meeting.modules.meeting.constant.enums.MeetingAnnotationAction;

public record MeetingDrawingOperationRequest(
    @NotNull(message = "{validation.meeting.annotation.request.invalid}") UUID operationId,
    @Min(value = 0, message = "{validation.meeting.annotation.request.invalid}") long epoch,
    @NotNull(message = "{validation.meeting.annotation.request.invalid}") MeetingAnnotationAction action,
    UUID objectId,
    @Min(value = 0, message = "{validation.meeting.annotation.request.invalid}") long expectedVersion,
    @Valid MeetingAnnotationObjectRequest object,
    @Min(value = 0, message = "{validation.meeting.annotation.request.invalid}") long presentationVersion,
    @Min(value = 0, message = "{validation.meeting.annotation.request.invalid}") int pageNumber
) {
}
