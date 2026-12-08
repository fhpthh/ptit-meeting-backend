package org.ptit.meeting.modules.auth.service.impl;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.ptit.meeting.common.constant.CacheNames;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.data.domain.PageRequest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ptit.meeting.common.constant.ErrorConstants;
import org.ptit.meeting.common.constant.StatusCode;
import org.ptit.meeting.exception.BusinessException;
import org.ptit.meeting.modules.auth.constant.AuthErrorConstants;
import org.ptit.meeting.modules.auth.constant.enums.AccountType;
import org.ptit.meeting.modules.auth.constant.enums.RoleCode;
import org.ptit.meeting.modules.auth.constant.enums.UserStatus;
import org.ptit.meeting.modules.auth.entity.User;
import org.ptit.meeting.modules.auth.entity.UserRole;
import org.ptit.meeting.modules.auth.repository.RoleRepository;
import org.ptit.meeting.modules.auth.repository.UserRepository;
import org.ptit.meeting.modules.auth.repository.UserRoleRepository;
import org.ptit.meeting.modules.auth.service.UserService;
import org.ptit.meeting.utils.PtitAccountUtils;
import org.ptit.meeting.modules.student.service.LegacyStudentStructureSyncService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Slf4j
@Service
@RequiredArgsConstructor
public class UserServiceImpl implements UserService {

  private final UserRepository userRepository;
  private final RoleRepository roleRepository;
  private final UserRoleRepository userRoleRepository;
  private final PasswordEncoder passwordEncoder;
  private final LegacyStudentStructureSyncService studentStructureSync;

  @Override
  @Transactional(readOnly = true)
  public User authenticateWithPassword(String username, String rawPassword) {
    log.info("(authenticateWithPassword) username: {}", username);

    String cleanUsername = username != null ? username.trim() : "";

    // Bắt buộc sinh viên phải nhập mã đầy đủ hoặc email trường, không cho phép dùng mã rút gọn (VD: B22CN356)
    if (PtitAccountUtils.isShortStudentCode(cleanUsername)) {
      log.warn("(authenticateWithPassword) Short student code is rejected: {}", cleanUsername);
      throw new BusinessException(
          StatusCode.AUTHENTICATION_FAILED,
          AuthErrorConstants.SHORT_CODE_NOT_ALLOWED
      );
    }

    User user = userRepository.findByEmailOrCode(cleanUsername.toLowerCase(), cleanUsername.toUpperCase())
        .or(() -> userRepository.findByEmailOrCode(cleanUsername, cleanUsername))
        .orElseThrow(() -> new BusinessException(
            StatusCode.AUTHENTICATION_FAILED,
            AuthErrorConstants.INVALID_CREDENTIALS
        ));

    if (user.getPasswordHash() == null || !passwordEncoder.matches(rawPassword, user.getPasswordHash())) {
      log.warn("(authenticateWithPassword) Password mismatch for username: {}", username);
      throw new BusinessException(
          StatusCode.AUTHENTICATION_FAILED,
          AuthErrorConstants.INVALID_CREDENTIALS
      );
    }

    enrichAuthorities(user);
    return user;
  }

  @Override
  public void validateUserStatus(User user) {
    if (!user.isActive()) {
      log.warn("(validateUserStatus) User is not active: userId={}, status={}", user.getId(),
          user.getStatus());
      throw new BusinessException(StatusCode.ACCOUNT_LOCKED, AuthErrorConstants.ACCOUNT_LOCKED);
    }
  }

  @Override
  @Transactional(readOnly = true)
  public User getUserById(Long userId) {
    User user = userRepository.findById(userId)
        .orElseThrow(() -> BusinessException.notExisted(ErrorConstants.DATA_NOT_FOUND, userId));
    enrichAuthorities(user);
    return user;
  }

  @Override
  @Transactional(readOnly = true)
  public List<User> getUsersByIds(Collection<Long> userIds) {
    if (userIds == null || userIds.isEmpty()) {
      return List.of();
    }
    return userRepository.findAllById(userIds);
  }

  @Override
  @Transactional(readOnly = true)
  public List<Long> findActiveUserIdsByAccountTypes(Collection<AccountType> accountTypes) {
    if (accountTypes == null || accountTypes.isEmpty()) {
      return List.of();
    }
    return userRepository.findIdsByAccountTypeInAndStatus(accountTypes, UserStatus.ACTIVE);
  }

  @Override
  @Transactional(readOnly = true)
  public List<Long> findActiveUserIdsByIds(Collection<Long> userIds) {
    if (userIds == null || userIds.isEmpty()) {
      return List.of();
    }
    return userRepository.findIdsByIdInAndStatus(userIds, UserStatus.ACTIVE);
  }

  @Override
  @Transactional(readOnly = true)
  public Map<String, Long> findActiveUserIdsByEmails(Collection<String> emails) {
    if (emails == null || emails.isEmpty()) {
      return Map.of();
    }
    // Normalize emails to lowercase before querying for case-insensitive matching.
    Set<String> normalizedEmails = emails.stream()
        .filter(email -> email != null && !email.isBlank())
        .map(email -> email.trim().toLowerCase(Locale.ROOT))
        .collect(Collectors.toCollection(java.util.LinkedHashSet::new));
    if (normalizedEmails.isEmpty()) {
      return Map.of();
    }
    Map<String, Long> resolved = new LinkedHashMap<>();
    for (User user : userRepository.findByEmailLowerInAndStatus(normalizedEmails, UserStatus.ACTIVE)) {
      if (user.getEmail() != null) {
        resolved.put(user.getEmail().trim().toLowerCase(Locale.ROOT), user.getId());
      }
    }
    return resolved;
  }

  @Override
  @Transactional(readOnly = true)
  public List<Long> findActiveUserIdsByDepartment(String department) {
    if (department == null || department.isBlank()) {
      return List.of();
    }
    return userRepository.findIdsByDepartmentIgnoreCaseAndStatus(department.trim(), UserStatus.ACTIVE);
  }

  @Override
  @Transactional(readOnly = true)
  public List<String> findActiveDepartments() {
    return userRepository.findDistinctDepartmentsByStatus(UserStatus.ACTIVE);
  }

  @Override
  @Transactional(readOnly = true)
  public List<User> searchLecturers(String keyword) {
    String normalized = keyword == null || keyword.isBlank() ? null : keyword.trim();
    return userRepository.searchActiveLecturers(AccountType.LECTURER, UserStatus.ACTIVE,
        normalized, PageRequest.of(0, 20));
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<User> findLecturer(String identifier) {
    if (identifier == null || identifier.isBlank()) return Optional.empty();
    String value = identifier.trim();
    List<User> byIdentifier = Stream.concat(userRepository.findByEmailIgnoreCase(value).stream(),
            userRepository.findAllByCodeIgnoreCase(value).stream())
        .filter(user -> user.getAccountType() == AccountType.LECTURER && user.isActive())
        .collect(java.util.stream.Collectors.toMap(User::getId, user -> user, (first, second) -> first))
        .values().stream().toList();
    if (!byIdentifier.isEmpty()) return byIdentifier.size() == 1
        ? Optional.of(byIdentifier.getFirst()) : Optional.empty();
    List<User> byName = userRepository.findAllByFullNameIgnoreCaseAndAccountTypeAndStatus(
        value, AccountType.LECTURER, UserStatus.ACTIVE);
    return byName.size() == 1 ? Optional.of(byName.getFirst()) : Optional.empty();
  }

  @Override
  @Transactional(readOnly = true)
  public Optional<User> findActiveStudent(String identifier) {
    if (identifier == null || identifier.isBlank() || identifier.length() > 100) {
      return Optional.empty();
    }
    String value = identifier.trim();
    List<User> matches = Stream.concat(
            userRepository.findByEmailIgnoreCase(value).stream(),
            Stream.of(value, PtitAccountUtils.normalizeToFullStudentCode(value),
                    PtitAccountUtils.normalizeToShortStudentCode(value))
                .distinct()
                .flatMap(code -> userRepository.findAllByCodeIgnoreCase(code).stream()))
        .filter(user -> user.getAccountType() == AccountType.STUDENT && user.isActive())
        .collect(java.util.stream.Collectors.toMap(User::getId, user -> user, (first, second) -> first))
        .values().stream().toList();
    return matches.size() == 1 ? Optional.of(matches.getFirst()) : Optional.empty();
  }

  @Override
  @Transactional
  @CacheEvict(cacheNames = CacheNames.USER_PROFILES, key = "#result.id")
  public User findOrCreateByEmail(String email, String fullName, String code,
      AccountType accountType) {
    log.info("(findOrCreateByEmail) email: {}, code: {}, accountType: {}", email, code,
        accountType);
    String normalizedEmail = email != null ? email.trim().toLowerCase() : null;
    String normalizedCode = PtitAccountUtils.normalizeToFullStudentCode(code);
    // Tầng 1: Tìm ưu tiên theo email chính thức
    Optional<User> userOpt = Optional.empty();
    if (normalizedEmail != null) {
      userOpt = userRepository.findByEmail(normalizedEmail);
    }
    // Tầng 2: Tìm theo mã sinh viên chuẩn có "DC" (VD: B22DCCN356)
    if (userOpt.isEmpty() && normalizedCode != null && !normalizedCode.isBlank()) {
      userOpt = userRepository.findByCode(normalizedCode);
    }
    // Tầng 3: Tìm theo mã rút gọn không có "DC" (VD: B22CN356)
    if (userOpt.isEmpty() && normalizedCode != null && !normalizedCode.isBlank()) {
      String shortCode = PtitAccountUtils.normalizeToShortStudentCode(normalizedCode);
      userOpt = userRepository.findByCode(shortCode);
    }
    return userOpt
        .map(existingUser -> {
          boolean modified = false;
          // Đồng bộ email chuẩn từ Outlook vào nếu trước đó lưu email tạm
          if (normalizedEmail != null && !normalizedEmail.equalsIgnoreCase(
              existingUser.getEmail())) {
            log.info("(findOrCreateByEmail) Updating user email with Outlook email: '{}' -> '{}'",
                existingUser.getEmail(), normalizedEmail);
            existingUser.setEmail(normalizedEmail);
            modified = true;
          }
          if (normalizedCode != null && !normalizedCode.equalsIgnoreCase(existingUser.getCode())) {
            existingUser.setCode(normalizedCode);
            modified = true;
          }
          // Khởi tạo mật khẩu mặc định nếu tài khoản sinh viên trước đó chưa có mật khẩu
          if (existingUser.getAccountType() == AccountType.STUDENT && existingUser.getPasswordHash() == null) {
            existingUser.setPasswordHash(passwordEncoder.encode(PtitAccountUtils.DEFAULT_PASSWORD));
            existingUser.setMustChangePassword(true);
            modified = true;
          }
          if (modified) {
            existingUser = userRepository.save(existingUser);
          }
          User synced = syncUserProfile(existingUser, fullName, normalizedCode);
          enrichAuthorities(synced);
          return synced;
        })
        .orElseGet(() -> {
          log.info("(findOrCreateByEmail) JIT provisioning new user: {}", email);
          String defaultPasswordHash = (accountType == AccountType.STUDENT)
              ? passwordEncoder.encode(PtitAccountUtils.DEFAULT_PASSWORD)
              : null;
          boolean mustChangePassword = (accountType == AccountType.STUDENT);

          User newUser = User.builder()
              .email(normalizedEmail)
              .fullName(fullName != null && !fullName.isBlank() ? fullName : email)
              .code(normalizedCode)
              .passwordHash(defaultPasswordHash)
              .accountType(accountType)
              .status(UserStatus.ACTIVE)
              .mustChangePassword(mustChangePassword)
              .build();
          User saved = userRepository.save(newUser);
          RoleCode defaultRole = (accountType == AccountType.STUDENT)
              ? RoleCode.ROLE_STUDENT
              : RoleCode.ROLE_LECTURER;
          roleRepository.findByCode(defaultRole.name()).ifPresent(role -> {
            userRoleRepository.save(UserRole.builder()
                .userId(saved.getId())
                .roleId(role.getId())
                .build());
          });
          enrichAuthorities(saved);
          return saved;
        });
  }

  @Override
  @Transactional
  @CacheEvict(cacheNames = CacheNames.USER_PROFILES, key = "#result.id")
  public User syncUserProfile(User user, String fullName, String code) {
    boolean modified = false;
    if (fullName != null && !fullName.isBlank() && !fullName.equals(user.getFullName())) {
      log.info("(syncUserProfile) Auto-updating fullName for user {}: '{}' -> '{}'",
          user.getEmail(), user.getFullName(), fullName);
      user.setFullName(fullName);
      modified = true;
    }
    if (code != null && !code.isBlank() && (user.getCode() == null || user.getCode().isBlank())) {
      log.info("(syncUserProfile) Auto-updating student code for user {}: '{}'", user.getEmail(),
          code);
      user.setCode(code);
      modified = true;
    }
    if (modified) {
      User saved = userRepository.save(user);
      if (saved.getAccountType() == AccountType.STUDENT) studentStructureSync.synchronize(saved);
      enrichAuthorities(saved);
      return saved;
    }
    return user;
  }

  @Override
  @Transactional
  @CacheEvict(cacheNames = CacheNames.USER_PROFILES, key = "#result.id")
  public User findOrCreateStudent(String studentCode, String fullName, String department,
      String email) {
    String normalizedCode = PtitAccountUtils.normalizeToFullStudentCode(studentCode);
    if (normalizedCode == null || normalizedCode.isBlank()) {
      throw BusinessException.invalidInput("validation.student.code.required");
    }
    // Tự động sinh email chuẩn Office 365 PTIT nếu chưa có
    String targetEmail = (email != null && !email.isBlank())
        ? email.trim().toLowerCase()
        : PtitAccountUtils.generateStudentEmail(fullName, normalizedCode);
    // 1. Kiểm tra tồn tại theo mã sinh viên (cả bản đầy đủ lẫn bản rút gọn)
    Optional<User> userOpt = userRepository.findByCode(normalizedCode);
    if (userOpt.isEmpty()) {
      String shortCode = PtitAccountUtils.normalizeToShortStudentCode(normalizedCode);
      userOpt = userRepository.findByCode(shortCode);
    }
    // 2. Kiểm tra tồn tại theo email
    if (userOpt.isEmpty() && targetEmail != null) {
      userOpt = userRepository.findByEmail(targetEmail);
    }
    // 3. Nếu sinh viên đã tồn tại, đồng bộ thông tin nếu cần
    if (userOpt.isPresent()) {
      User existing = userOpt.get();
      boolean modified = false;
      if (existing.getCode() == null || !existing.getCode().equalsIgnoreCase(normalizedCode)) {
        existing.setCode(normalizedCode);
        modified = true;
      }
      if (fullName != null && !fullName.isBlank() && !fullName.equals(existing.getFullName())) {
        existing.setFullName(fullName.trim());
        modified = true;
      }
      if (department != null && !department.isBlank() && existing.getDepartment() == null) {
        existing.setDepartment(department.trim());
        modified = true;
      }
      // Đảm bảo sinh viên luôn có mật khẩu mặc định Ptit@123 nếu trước đó chưa có mật khẩu
      if (existing.getPasswordHash() == null) {
        existing.setPasswordHash(passwordEncoder.encode(PtitAccountUtils.DEFAULT_PASSWORD));
        existing.setMustChangePassword(true);
        modified = true;
      }
      if (modified) {
        existing = userRepository.save(existing);
      }
      studentStructureSync.synchronize(existing);
      enrichAuthorities(existing);
      return existing;
    }
    // 4. Khởi tạo tài khoản mới với mật khẩu mặc định Ptit@123 được mã hóa BCrypt
    User newStudent = User.builder()
        .code(normalizedCode)
        .fullName(fullName != null && !fullName.isBlank() ? fullName.trim() : normalizedCode)
        .email(targetEmail)
        .department(department != null ? department.trim() : null)
        .passwordHash(passwordEncoder.encode(PtitAccountUtils.DEFAULT_PASSWORD))
        .accountType(AccountType.STUDENT)
        .status(UserStatus.ACTIVE)
        .mustChangePassword(true) // Yêu cầu đổi mật khẩu ở lần đăng nhập thường đầu tiên
        .build();
    User saved = userRepository.save(newStudent);
    studentStructureSync.synchronize(saved);
    // Gán vai trò ROLE_STUDENT
    roleRepository.findByCode(RoleCode.ROLE_STUDENT.name()).ifPresent(role -> {
      userRoleRepository.save(UserRole.builder()
          .userId(saved.getId())
          .roleId(role.getId())
          .build());
    });
    enrichAuthorities(saved);
    return saved;
  }

  @Override
  @Transactional
  @CacheEvict(cacheNames = CacheNames.USER_PROFILES, key = "#result.id")
  public User findOrCreateLecturer(String code, String fullName, String email, String department) {
    String cleanCode = code != null ? code.trim() : null;
    String cleanEmail = email != null ? email.trim().toLowerCase() : null;
    String cleanFullName = fullName != null ? fullName.trim() : null;

    if (cleanCode == null && cleanEmail == null) {
      throw BusinessException.invalidInput("validation.lecturer.code.required");
    }

    // 1. Tìm kiếm giảng viên đã tồn tại theo mã GV hoặc email
    Optional<User> existingOpt = Optional.empty();
    if (cleanCode != null) {
      existingOpt = userRepository.findByCode(cleanCode);
    }
    if (existingOpt.isEmpty() && cleanEmail != null) {
      existingOpt = userRepository.findByEmail(cleanEmail);
    }

    // 2. Nếu đã tồn tại, đồng bộ bổ sung thông tin
    if (existingOpt.isPresent()) {
      User existing = existingOpt.get();
      boolean modified = false;

      if (cleanCode != null && (existing.getCode() == null || !cleanCode.equalsIgnoreCase(existing.getCode()))) {
        existing.setCode(cleanCode);
        modified = true;
      }
      if (cleanFullName != null && !cleanFullName.equals(existing.getFullName())) {
        existing.setFullName(cleanFullName);
        modified = true;
      }
      if (cleanEmail != null && !cleanEmail.equalsIgnoreCase(existing.getEmail())) {
        existing.setEmail(cleanEmail);
        modified = true;
      }
      if (department != null && !department.trim().equalsIgnoreCase(existing.getDepartment())) {
        existing.setDepartment(department.trim());
        modified = true;
      }
      // Đảm bảo có mật khẩu khởi tạo nếu trước đó chưa có
      if (existing.getPasswordHash() == null) {
        existing.setPasswordHash(passwordEncoder.encode(PtitAccountUtils.DEFAULT_PASSWORD));
        existing.setMustChangePassword(true);
        modified = true;
      }
      if (modified) {
        existing = userRepository.save(existing);
      }
      enrichAuthorities(existing);
      return existing;
    }

    // 3. Khởi tạo tài khoản Giảng viên mới
    User newLecturer = User.builder()
        .code(cleanCode)
        .fullName(cleanFullName != null ? cleanFullName : cleanCode)
        .email(cleanEmail)
        .department(department)
        .passwordHash(passwordEncoder.encode(PtitAccountUtils.DEFAULT_PASSWORD))
        .accountType(AccountType.LECTURER)
        .status(UserStatus.ACTIVE)
        .mustChangePassword(true) // Bắt buộc đổi MK ở lần đăng nhập tay đầu tiên
        .build();

    User saved = userRepository.save(newLecturer);

    // Gán vai trò ROLE_LECTURER
    roleRepository.findByCode(RoleCode.ROLE_LECTURER.name()).ifPresent(role -> {
      userRoleRepository.save(UserRole.builder()
          .userId(saved.getId())
          .roleId(role.getId())
          .build());
    });

    enrichAuthorities(saved);
    return saved;
  }

  @Override
  @Transactional
  @CacheEvict(cacheNames = CacheNames.USER_PROFILES, key = "#result.id")
  public User changePassword(Long userId, String oldPassword, String newPassword) {
    log.info("(changePassword) userId: {}", userId);

    User user = getUserById(userId);

    if (user.getPasswordHash() == null || !passwordEncoder.matches(oldPassword, user.getPasswordHash())) {
      log.warn("(changePassword) Old password mismatch for userId: {}", userId);
      throw new BusinessException(
          StatusCode.AUTHENTICATION_FAILED,
          AuthErrorConstants.OLD_PASSWORD_INCORRECT
      );
    }

    user.setPasswordHash(passwordEncoder.encode(newPassword));
    user.setMustChangePassword(false);
    User saved = userRepository.save(user);
    enrichAuthorities(saved);
    return saved;
  }

  @Override
  @Transactional(readOnly = true)
  public void enrichAuthorities(User user) {
    user.setRoles(roleRepository.findRoleCodesByUserId(user.getId()));
    user.setPermissions(roleRepository.findPermissionCodesByUserId(user.getId()));
  }
}
