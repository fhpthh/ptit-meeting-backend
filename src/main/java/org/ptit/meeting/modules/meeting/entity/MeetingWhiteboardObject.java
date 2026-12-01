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

@Entity
@Table(name = "meeting_whiteboard_objects", indexes = {
    @Index(name = "idx_whiteboard_room_page", columnList = "room_id,page_number")
}, uniqueConstraints = {
    @UniqueConstraint(name = "uk_whiteboard_room_object", columnNames = {"room_id", "object_id"})
})
@Getter
@Setter
@NoArgsConstructor(access = PROTECTED)
public class MeetingWhiteboardObject extends BaseEntity {
  @Column(name = "room_id", nullable = false, updatable = false, length = 36)
  private String roomId;

  @Column(name = "object_id", nullable = false, updatable = false, length = 36)
  private String objectId;

  @Column(name = "page_number", nullable = false, updatable = false, columnDefinition = "int default 1")
  private int pageNumber;

  @Column(name = "payload", nullable = false, columnDefinition = "text")
  private String payload;

  public MeetingWhiteboardObject(String roomId, String objectId, int pageNumber) {
    this.roomId = roomId;
    this.objectId = objectId;
    this.pageNumber = pageNumber;
  }
}
