package org.ptit.meeting.modules.meeting.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.ptit.meeting.common.base.BaseEntity;

import static lombok.AccessLevel.PROTECTED;

/** Persisted drawing content on a session's whiteboard page. */
@Entity
@Table(name = "meeting_session_whiteboard_objects", indexes = {
    @Index(name = "idx_whiteboard_session_page", columnList = "runtime_session_id,page_number")
}, uniqueConstraints = {
    @UniqueConstraint(name = "uk_whiteboard_session_object", columnNames = {"runtime_session_id", "object_id"})
})
@Getter
@Setter
@NoArgsConstructor(access = PROTECTED)
public class MeetingWhiteboard extends BaseEntity {
  @Column(name = "runtime_session_id", nullable = false, updatable = false, length = 36)
  private String runtimeSessionId;

  @Column(name = "object_id", nullable = false, updatable = false, length = 36)
  private String objectId;

  @Column(name = "page_number", nullable = false, updatable = false, columnDefinition = "int default 1")
  private int pageNumber;

  @Column(name = "payload", nullable = false, columnDefinition = "text")
  private String payload;

  public MeetingWhiteboard(String runtimeSessionId, String objectId, int pageNumber) {
    this.runtimeSessionId = runtimeSessionId;
    this.objectId = objectId;
    this.pageNumber = pageNumber;
  }
}
