package org.ptit.meeting.modules.auth.controller;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.ptit.meeting.common.dto.response.PageResponseDTO;
import org.ptit.meeting.common.wrapper.BaseResponse;
import org.ptit.meeting.modules.auth.dto.request.StaffAdminSaveRequest;
import org.ptit.meeting.modules.auth.dto.request.StaffAdminSearchRequest;
import org.ptit.meeting.modules.auth.dto.request.StaffAdminStatusRequest;
import org.ptit.meeting.modules.auth.dto.response.StaffAdminResponse;
import org.ptit.meeting.modules.auth.service.StaffAdminService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/admin/staff")
@PreAuthorize("hasRole('ADMIN')")
@RequiredArgsConstructor
public class StaffAdminController {
  private final StaffAdminService service;

  @GetMapping
  public BaseResponse<PageResponseDTO<StaffAdminResponse>> search(
      @Valid @ModelAttribute StaffAdminSearchRequest request) {
    return BaseResponse.success(service.search(request));
  }

  @GetMapping("/{id}")
  public BaseResponse<StaffAdminResponse> get(@PathVariable Long id) {
    return BaseResponse.success(service.get(id));
  }

  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public BaseResponse<StaffAdminResponse> create(@Valid @RequestBody StaffAdminSaveRequest request) {
    return BaseResponse.created(service.create(request));
  }

  @PutMapping("/{id}")
  public BaseResponse<StaffAdminResponse> update(
      @PathVariable Long id, @Valid @RequestBody StaffAdminSaveRequest request) {
    return BaseResponse.success(service.update(id, request));
  }

  @PatchMapping("/{id}/status")
  public BaseResponse<StaffAdminResponse> changeStatus(
      @PathVariable Long id, @Valid @RequestBody StaffAdminStatusRequest request) {
    return BaseResponse.success(service.changeStatus(id, request.status()));
  }

  @DeleteMapping("/{id}")
  public BaseResponse<Void> delete(@PathVariable Long id) {
    service.delete(id);
    return BaseResponse.success((Void) null);
  }
}
