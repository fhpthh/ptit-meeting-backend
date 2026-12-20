package org.ptit.meeting.modules.meeting.repository;

import jakarta.persistence.LockModeType;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import org.ptit.meeting.modules.meeting.constant.enums.SessionStatus;
import org.ptit.meeting.modules.meeting.entity.MeetingSession;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MeetingRuntimeSessionRepository
    extends JpaRepository<MeetingSession, Long> {

  @EntityGraph(attributePaths = "room")
  Optional<MeetingSession> findByPublicId(String publicId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select session from MeetingSession session where session.publicId = :publicId")
  Optional<MeetingSession> findByPublicIdForUpdate(@Param("publicId") String publicId);

  @EntityGraph(attributePaths = "room")
  Optional<MeetingSession> findByProviderRoomName(String providerRoomName);

  List<MeetingSession> findAllByRoomIdAndStatus(Long roomId, SessionStatus status);

  List<MeetingSession> findAllByRoom_PublicIdAndStatus(String roomId, SessionStatus status);

  @EntityGraph(attributePaths = "room")
  List<MeetingSession> findAllByStatus(SessionStatus status);

  @Query("select session.publicId from MeetingSession session "
      + "where session.status = :status and session.scheduledEnd <= :now")
  List<String> findExpiredSessionIds(
      @Param("status") SessionStatus status,
      @Param("now") LocalDateTime now
  );

  @Query("select session.publicId from MeetingSession session where session.cleanupPending = true")
  List<String> findPendingCleanupIds();

  @EntityGraph(attributePaths = "room")
  List<MeetingSession> findAllByRoom_PublicIdOrderByScheduledStartAsc(
      String meetingRoomId
  );

  @Query("""
      select session from MeetingSession session join fetch session.room room
      where room.roomType = EVENT and room.status = ACTIVE
        and ((:history = true and session.status = ENDED)
          or (:history = false and (session.status = LIVE
            or (session.status = SCHEDULED and session.scheduledEnd > :now
              and (:endExclusive is null or session.scheduledStart < :endExclusive)))))
        and (:keyword = '' or locate(:keyword, lower(room.name)) > 0
          or locate(:keyword, lower(session.title)) > 0
          or locate(:keyword, lower(coalesce(room.description, ''))) > 0)
      order by case when session.status = LIVE then 0 else 1 end,
        case when :history = true then session.scheduledStart end desc,
        session.scheduledStart, session.id
      """)
  Slice<MeetingSession> findEventAgenda(
      @Param("now") LocalDateTime now,
      @Param("endExclusive") LocalDateTime endExclusive,
      @Param("history") boolean history,
      @Param("keyword") String keyword,
      Pageable pageable
  );
}
