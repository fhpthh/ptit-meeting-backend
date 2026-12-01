package org.ptit.meeting.modules.meeting.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.ptit.meeting.common.wrapper.BaseResponse;
import org.ptit.meeting.modules.meeting.dto.request.MeetingAnnotationOperationRequest;
import org.ptit.meeting.modules.meeting.dto.request.MeetingAnnotationSettingRequest;
import org.ptit.meeting.modules.meeting.dto.response.*;
import org.ptit.meeting.modules.meeting.service.MeetingAnnotationService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/meeting-runtime-sessions/{sessionId}/annotations")
@RequiredArgsConstructor
public class MeetingAnnotationController {
  private final MeetingAnnotationService annotationService;

  @GetMapping
  public BaseResponse<MeetingAnnotationSnapshotResponse> getSnapshot(
      @PathVariable String sessionId, @RequestParam String trackSid,
      @RequestParam(required = false) String shareId,
      @RequestParam(required = false) Long version,
      @AuthenticationPrincipal(expression = "userId") Long userId) {
    return BaseResponse.success(annotationService.getSnapshot(sessionId, trackSid, shareId, version, userId));
  }

  @PostMapping("/operations")
  public BaseResponse<MeetingAnnotationEventResponse> apply(
      @PathVariable String sessionId, @Valid @RequestBody MeetingAnnotationOperationRequest request,
      @AuthenticationPrincipal(expression = "userId") Long userId) {
    return BaseResponse.success(annotationService.apply(sessionId, request, userId));
  }

  @GetMapping("/settings")
  public BaseResponse<MeetingAnnotationSettingResponse> getSetting(
      @PathVariable String sessionId, @AuthenticationPrincipal(expression = "userId") Long userId) {
    return BaseResponse.success(annotationService.getSetting(sessionId, userId));
  }

  @PatchMapping("/settings")
  public BaseResponse<MeetingAnnotationSettingResponse> updateSetting(
      @PathVariable String sessionId, @Valid @RequestBody MeetingAnnotationSettingRequest request,
      @AuthenticationPrincipal(expression = "userId") Long userId) {
    return BaseResponse.success(annotationService.updateSetting(sessionId, request, userId));
  }
}
