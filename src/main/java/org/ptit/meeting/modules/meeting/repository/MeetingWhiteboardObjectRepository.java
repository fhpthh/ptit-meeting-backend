package org.ptit.meeting.modules.meeting.repository;

import java.util.List;
import java.util.Optional;
import java.time.Instant;
import org.ptit.meeting.modules.meeting.entity.MeetingWhiteboardObject;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MeetingWhiteboardObjectRepository extends JpaRepository<MeetingWhiteboardObject, String> {
  Optional<MeetingWhiteboardObject> findByRoomIdAndObjectId(String roomId, String objectId);
  List<MeetingWhiteboardObject> findAllByRoomIdAndPageNumber(String roomId, int pageNumber);
  long countByRoomIdAndPageNumber(String roomId, int pageNumber);

  interface PageSummary {
    Integer getPageNumber();
    Instant getUpdatedAt();
  }

  @Query("select object.pageNumber as pageNumber, max(object.updatedAt) as updatedAt "
      + "from MeetingWhiteboardObject object where object.roomId = :roomId group by object.pageNumber")
  List<PageSummary> summarizePages(@Param("roomId") String roomId);

  @Modifying
  @Query("delete from MeetingWhiteboardObject object where object.roomId = :roomId and object.pageNumber = :pageNumber")
  void deletePage(@Param("roomId") String roomId, @Param("pageNumber") int pageNumber);
}
