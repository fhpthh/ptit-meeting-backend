package org.ptit.meeting.modules.notification.repository;

import java.util.Optional;
import org.ptit.meeting.modules.notification.entity.UserZaloLink;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Repository quản lý bản ghi liên kết tài khoản Zalo của người dùng.
 */
public interface UserZaloLinkRepository extends JpaRepository<UserZaloLink, String> {

  Optional<UserZaloLink> findByUserId(Long userId);

  Optional<UserZaloLink> findByUserIdAndActiveTrue(Long userId);

  Optional<UserZaloLink> findByZaloChatIdAndActiveTrue(String zaloChatId);
}
