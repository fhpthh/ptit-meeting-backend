package org.ptit.meeting.modules.meeting.dto.response;

import java.util.List;
import java.util.UUID;
import org.ptit.meeting.modules.meeting.constant.enums.MeetingAnnotationTool;
import org.ptit.meeting.modules.meeting.dto.MeetingAnnotationPointDTO;

public record MeetingAnnotationObjectResponse(
    UUID id, MeetingAnnotationTool tool, String color, int width,
    List<MeetingAnnotationPointDTO> points, String text, Long createdByUserId,
    long version, long order, boolean deleted, UUID lastOperationId, List<Integer> breaks
) {
}
