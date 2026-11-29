package org.ptit.meeting.modules.notification.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.ptit.meeting.common.base.BaseEntity;

/**
 * Lưu ánh xạ giữa tài khoản hệ thống (userId) và phòng chat Zalo Bot (zaloChatId).
 */
@Entity
@Table(
    name = "user_zalo_links",
    indexes = {
        @Index(name = "idx_user_zalo_links_user", columnList = "user_id", unique = true),
        @Index(name = "idx_user_zalo_links_chat", columnList = "zalo_chat_id", unique = true)
    }
)
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UserZaloLink extends BaseEntity {

  @Column(name = "user_id", nullable = false, unique = true)
  private Long userId;

  @Column(name = "zalo_chat_id", nullable = false, unique = true, length = 100)
  private String zaloChatId;

  @Column(name = "zalo_display_name", length = 150)
  private String zaloDisplayName;

  @Column(name = "active", nullable = false)
  @Builder.Default
  private boolean active = true;

  @Column(name = "linked_at", nullable = false)
  private Instant linkedAt;
}
