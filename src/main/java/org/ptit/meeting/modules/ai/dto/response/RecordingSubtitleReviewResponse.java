package org.ptit.meeting.modules.ai.dto.response;

import java.util.List;
import tools.jackson.databind.JsonNode;

public record RecordingSubtitleReviewResponse(
    String draftId, long revision, Long publishedRevision, boolean deleted, JsonNode document,
    List<String> warnings) {
  public RecordingSubtitleReviewResponse {
    warnings = List.copyOf(warnings);
  }

  public RecordingSubtitleReviewResponse(
      String draftId, long revision, Long publishedRevision, boolean deleted, JsonNode document) {
    this(draftId, revision, publishedRevision, deleted, document, List.of());
  }
}
