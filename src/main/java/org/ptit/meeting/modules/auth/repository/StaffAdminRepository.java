package org.ptit.meeting.modules.auth.repository;

import java.util.Optional;
import org.ptit.meeting.modules.auth.constant.enums.AccountType;
import org.ptit.meeting.modules.auth.constant.enums.UserStatus;
import org.ptit.meeting.modules.auth.entity.User;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface StaffAdminRepository extends JpaRepository<User, Long> {
  @Query(StaffAdminQueries.SEARCH)
  Page<User> search(@Param("type") AccountType type, @Param("status") UserStatus status,
      @Param("keyword") String keyword, Pageable pageable);

  Optional<User> findByIdAndAccountType(Long id, AccountType type);
}
