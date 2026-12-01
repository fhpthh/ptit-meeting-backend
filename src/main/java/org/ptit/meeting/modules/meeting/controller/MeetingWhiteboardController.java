package org.ptit.meeting.modules.meeting.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.ptit.meeting.common.wrapper.BaseResponse;
import org.ptit.meeting.modules.meeting.dto.request.MeetingDrawingOperationRequest;
import org.ptit.meeting.modules.meeting.dto.request.MeetingWhiteboardPresentationRequest;
import org.ptit.meeting.modules.meeting.dto.request.MeetingWhiteboardSettingRequest;
import org.ptit.meeting.modules.meeting.dto.request.MeetingWhiteboardPageRequest;
import org.ptit.meeting.modules.meeting.dto.response.MeetingWhiteboardResponse;
import org.ptit.meeting.modules.meeting.dto.response.MeetingWhiteboardResponse.ChangeResponse;
import org.ptit.meeting.modules.meeting.service.MeetingWhiteboardService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/meeting-runtime-sessions/{sessionId}/whiteboard")
@RequiredArgsConstructor
public class MeetingWhiteboardController {
  private final MeetingWhiteboardService whiteboardService;

  @GetMapping
  public BaseResponse<MeetingWhiteboardResponse> getSnapshot(@PathVariable String sessionId,
      @RequestParam(required = false) Long version,
      @AuthenticationPrincipal(expression = "userId") Long userId) {
    return BaseResponse.success(whiteboardService.getSnapshot(sessionId, version, userId));
  }

  @PostMapping("/operations")
  public BaseResponse<ChangeResponse> apply(@PathVariable String sessionId,
      @Valid @RequestBody MeetingDrawingOperationRequest request,
      @AuthenticationPrincipal(expression = "userId") Long userId) {
    return BaseResponse.success(whiteboardService.apply(sessionId, request, userId));
  }

  @PutMapping("/presentation")
  public BaseResponse<MeetingWhiteboardResponse> present(@PathVariable String sessionId,
      @Valid @RequestBody MeetingWhiteboardPresentationRequest request,
      @AuthenticationPrincipal(expression = "userId") Long userId) {
    return BaseResponse.success(whiteboardService.present(sessionId, request, userId));
  }

  @PatchMapping("/settings")
  public BaseResponse<MeetingWhiteboardResponse> updateSetting(@PathVariable String sessionId,
      @Valid @RequestBody MeetingWhiteboardSettingRequest request,
      @AuthenticationPrincipal(expression = "userId") Long userId) {
    return BaseResponse.success(whiteboardService.updateSetting(sessionId, request, userId));
  }

  @PutMapping("/page")
  public BaseResponse<MeetingWhiteboardResponse> changePage(@PathVariable String sessionId,
      @Valid @RequestBody MeetingWhiteboardPageRequest request,
      @AuthenticationPrincipal(expression = "userId") Long userId) {
    return BaseResponse.success(whiteboardService.changePage(sessionId, request, userId));
  }
}
