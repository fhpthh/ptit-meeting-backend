package org.ptit.meeting.modules.meeting.repository;

import jakarta.persistence.LockModeType;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.ptit.meeting.modules.meeting.entity.MeetingRoomSetting;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface MeetingRoomSettingRepository extends JpaRepository<MeetingRoomSetting, String> {

    Optional<MeetingRoomSetting> findByRoomId(String roomId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select setting from MeetingRoomSetting setting where setting.roomId = :roomId")
    Optional<MeetingRoomSetting> findByRoomIdForUpdate(@Param("roomId") String roomId);

    List<MeetingRoomSetting> findAllByRoomIdIn(Collection<String> roomIds);
}
