package org.ptit.meeting.modules.meeting.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import java.util.UUID;
import org.ptit.meeting.modules.meeting.constant.enums.MeetingAnnotationAction;

public record MeetingAnnotationOperationRequest(
    @NotNull(message = "{validation.meeting.annotation.request.invalid}") UUID operationId,
    @NotBlank(message = "{validation.meeting.annotation.request.invalid}")
    @Size(max = 100, message = "{validation.meeting.annotation.request.invalid}") String trackSid,
    @NotBlank(message = "{validation.meeting.annotation.request.invalid}")
    @Size(max = 36, message = "{validation.meeting.annotation.request.invalid}") String shareId,
    @Min(value = 0, message = "{validation.meeting.annotation.request.invalid}") long epoch,
    @NotNull(message = "{validation.meeting.annotation.request.invalid}") MeetingAnnotationAction action,
    UUID objectId,
    @Min(value = 0, message = "{validation.meeting.annotation.request.invalid}") long expectedVersion,
    @Valid MeetingAnnotationObjectRequest object
) {
  public MeetingDrawingOperationRequest drawingOperation() {
    return new MeetingDrawingOperationRequest(operationId, epoch, action, objectId, expectedVersion, object, 0, 0);
  }
}
