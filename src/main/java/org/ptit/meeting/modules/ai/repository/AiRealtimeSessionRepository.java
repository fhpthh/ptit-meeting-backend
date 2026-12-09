package org.ptit.meeting.modules.ai.repository;

import java.util.Optional;
import org.ptit.meeting.modules.ai.entity.AiRealtimeSession;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import jakarta.persistence.LockModeType;

public interface AiRealtimeSessionRepository extends JpaRepository<AiRealtimeSession, String> {
  Optional<AiRealtimeSession> findByRuntimeSessionId(String runtimeSessionId);

  @Lock(LockModeType.PESSIMISTIC_WRITE)
  @Query("select s from AiRealtimeSession s where s.runtimeSessionId = :sessionId")
  Optional<AiRealtimeSession> findForUpdate(@Param("sessionId") String sessionId);

  long countByWorkerIdAndStatusIn(String workerId,
      java.util.Collection<org.ptit.meeting.modules.ai.constant.enums.AiRealtimeStatus> statuses);
}
