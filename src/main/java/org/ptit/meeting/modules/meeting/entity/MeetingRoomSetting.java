package org.ptit.meeting.modules.meeting.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import org.ptit.meeting.common.base.BaseEntity;
import org.hibernate.annotations.DynamicUpdate;

import static lombok.AccessLevel.PROTECTED;

@Entity
@Table(
    name = "meeting_room_settings",
    uniqueConstraints = {
        @UniqueConstraint(name = "uk_meeting_room_settings_room", columnNames = "room_id")
    }
)
@Getter
@Setter
@DynamicUpdate
@NoArgsConstructor(access = PROTECTED)
public class MeetingRoomSetting extends BaseEntity {

  public static final int MAX_PARTICIPANTS = 100;

  @Column(name = "room_id", nullable = false, length = 36)
  private String roomId;

  @Column(name = "participant_mic_enabled", nullable = false)
  private boolean participantMicEnabled;

  @Column(name = "participant_camera_enabled", nullable = false)
  private boolean participantCameraEnabled;

  @Column(name = "participant_screen_share_enabled", nullable = false)
  private boolean participantScreenShareEnabled;

  @Column(name = "participant_annotation_enabled", nullable = false, columnDefinition = "boolean default false")
  private boolean participantAnnotationEnabled;

  @Column(name = "participant_whiteboard_enabled", nullable = false, columnDefinition = "boolean default false")
  private boolean participantWhiteboardEnabled;

  @Column(name = "whiteboard_epoch", nullable = false, columnDefinition = "bigint default 0")
  private long whiteboardEpoch;

  @Column(name = "whiteboard_version", nullable = false, columnDefinition = "bigint default 0")
  private long whiteboardVersion;

  @Column(name = "whiteboard_page_count", nullable = false, columnDefinition = "int default 1")
  private int whiteboardPageCount = 1;

  @Column(name = "whiteboard_active_page", nullable = false, columnDefinition = "int default 1")
  private int whiteboardActivePage = 1;

  @Column(name = "max_participants", nullable = false)
  private int maxParticipants;

  @Column(name = "join_before_minutes", nullable = false)
  private int joinBeforeMinutes;

  public MeetingRoomSetting(
      String roomId,
      boolean participantMicEnabled,
      boolean participantCameraEnabled,
      boolean participantScreenShareEnabled,
      int maxParticipants,
      int joinBeforeMinutes
  ) {
    this.roomId = roomId;
    this.participantMicEnabled = participantMicEnabled;
    this.participantCameraEnabled = participantCameraEnabled;
    this.participantScreenShareEnabled = participantScreenShareEnabled;
    this.maxParticipants = maxParticipants;
    this.joinBeforeMinutes = joinBeforeMinutes;
  }
}
