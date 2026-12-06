package org.ptit.meeting.modules.meeting.repository;

import java.util.List;
import java.util.Optional;
import java.time.Instant;
import org.ptit.meeting.modules.meeting.entity.MeetingWhiteboard;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MeetingWhiteboardRepository extends JpaRepository<MeetingWhiteboard, String> {
  Optional<MeetingWhiteboard> findByRuntimeSessionIdAndObjectId(String sessionId, String objectId);
  List<MeetingWhiteboard> findAllByRuntimeSessionIdAndPageNumber(String sessionId, int pageNumber);
  long countByRuntimeSessionIdAndPageNumber(String sessionId, int pageNumber);

  interface PageSummary {
    Integer getPageNumber();
    Instant getUpdatedAt();
  }

  @Query("select whiteboard.pageNumber as pageNumber, max(whiteboard.updatedAt) as updatedAt "
      + "from MeetingWhiteboard whiteboard where whiteboard.runtimeSessionId = :sessionId group by whiteboard.pageNumber")
  List<PageSummary> summarizePages(@Param("sessionId") String sessionId);

  @Modifying
  @Query("delete from MeetingWhiteboard whiteboard where whiteboard.runtimeSessionId = :sessionId and whiteboard.pageNumber = :pageNumber")
  void deletePage(@Param("sessionId") String sessionId, @Param("pageNumber") int pageNumber);
}
