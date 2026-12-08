package org.ptit.meeting.modules.auth.service.impl;

import static org.ptit.meeting.modules.auth.constant.enums.AccountType.STAFF;

import java.util.Locale;
import lombok.RequiredArgsConstructor;
import org.ptit.meeting.common.constant.CacheNames;
import org.ptit.meeting.common.dto.response.PageResponseDTO;
import org.ptit.meeting.exception.BusinessException;
import org.ptit.meeting.modules.auth.constant.AuthErrorConstants;
import org.ptit.meeting.modules.auth.constant.enums.RoleCode;
import org.ptit.meeting.modules.auth.constant.enums.UserStatus;
import org.ptit.meeting.modules.auth.dto.request.StaffAdminSaveRequest;
import org.ptit.meeting.modules.auth.dto.request.StaffAdminSearchRequest;
import org.ptit.meeting.modules.auth.dto.response.StaffAdminResponse;
import org.ptit.meeting.modules.auth.entity.Role;
import org.ptit.meeting.modules.auth.entity.User;
import org.ptit.meeting.modules.auth.entity.UserRole;
import org.ptit.meeting.modules.auth.mapper.StaffAdminMapper;
import org.ptit.meeting.modules.auth.repository.RoleRepository;
import org.ptit.meeting.modules.auth.repository.StaffAdminRepository;
import org.ptit.meeting.modules.auth.repository.UserRepository;
import org.ptit.meeting.modules.auth.repository.UserRoleRepository;
import org.ptit.meeting.modules.auth.service.StaffAdminService;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class StaffAdminServiceImpl implements StaffAdminService {
  private final StaffAdminRepository staff;
  private final UserRepository users;
  private final RoleRepository roles;
  private final UserRoleRepository userRoles;
  private final StaffAdminMapper mapper;

  @Override
  public PageResponseDTO<StaffAdminResponse> search(StaffAdminSearchRequest request) {
    String keyword = request.getKeyword();
    String pattern = keyword == null || keyword.isBlank() ? null
        : "%" + keyword.strip().toLowerCase(Locale.ROOT)
            .replace("!", "!!").replace("%", "!%").replace("_", "!_") + "%";
    return PageResponseDTO.from(staff.search(STAFF, request.getStatus(), pattern,
        PageRequest.of(request.getPage(), request.getSize(), Sort.by("fullName", "id")))
        .map(mapper::toResponse));
  }

  @Override
  public StaffAdminResponse get(Long id) {
    return mapper.toResponse(requireStaff(id));
  }

  @Override
  @Transactional
  public StaffAdminResponse create(StaffAdminSaveRequest request) {
    Role role = requireStaffRole();
    User user = User.builder().accountType(STAFF).status(UserStatus.ACTIVE)
        .mustChangePassword(false).build();
    applyProfile(user, request);
    user = staff.save(user);
    assignStaffRole(user, role);
    return mapper.toResponse(user);
  }

  @Override
  @Transactional
  @CacheEvict(cacheNames = CacheNames.USER_PROFILES, key = "#id")
  public StaffAdminResponse update(Long id, StaffAdminSaveRequest request) {
    Role role = requireStaffRole();
    User user = requireStaff(id);
    applyProfile(user, request);
    assignStaffRole(user, role);
    return mapper.toResponse(staff.save(user));
  }

  @Override
  @Transactional
  @CacheEvict(cacheNames = CacheNames.USER_PROFILES, key = "#id")
  public StaffAdminResponse changeStatus(Long id, UserStatus status) {
    if (status != UserStatus.ACTIVE && status != UserStatus.INACTIVE) {
      throw BusinessException.invalidInput(AuthErrorConstants.STAFF_STATUS_INVALID);
    }
    User user = requireStaff(id);
    user.setStatus(status);
    return mapper.toResponse(staff.save(user));
  }

  @Override
  @Transactional
  @CacheEvict(cacheNames = CacheNames.USER_PROFILES, key = "#id")
  public void delete(Long id) {
    changeStatus(id, UserStatus.INACTIVE);
  }

  private User requireStaff(Long id) {
    return staff.findByIdAndAccountType(id, STAFF)
        .orElseThrow(() -> BusinessException.notExisted(AuthErrorConstants.STAFF_NOT_FOUND));
  }

  private Role requireStaffRole() {
    return roles.lockByCode(RoleCode.ROLE_STAFF.name())
        .orElseThrow(() -> BusinessException.notExisted(AuthErrorConstants.STAFF_ROLE_MISSING));
  }

  private void assignStaffRole(User user, Role role) {
    if (!userRoles.existsByUserIdAndRoleId(user.getId(), role.getId())) {
      userRoles.save(UserRole.builder().userId(user.getId()).roleId(role.getId()).build());
    }
  }

  private void applyProfile(User user, StaffAdminSaveRequest request) {
    String code = request.code().toUpperCase(Locale.ROOT);
    String email = request.email().strip().toLowerCase(Locale.ROOT);
    if (users.findByEmailIgnoreCase(email).filter(other -> !other.getId().equals(user.getId())).isPresent()) {
      throw BusinessException.existed(AuthErrorConstants.STAFF_EMAIL_EXISTS);
    }
    if (users.findAllByCodeIgnoreCase(code).stream().anyMatch(other -> !other.getId().equals(user.getId()))) {
      throw BusinessException.existed(AuthErrorConstants.STAFF_CODE_EXISTS);
    }
    user.setCode(code);
    user.setFullName(request.fullName().strip());
    user.setEmail(email);
    user.setDepartment(request.department() == null || request.department().isBlank()
        ? null : request.department().strip());
  }
}
