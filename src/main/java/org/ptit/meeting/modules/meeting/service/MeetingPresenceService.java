package org.ptit.meeting.modules.meeting.service;

import java.time.Instant;

public interface MeetingPresenceService {

  void requireCapacity(String sessionId, String roomName, String identity, int maxParticipants);

  void participantJoined(String sessionId, String identity, String sid, Instant createdAt);

  void participantLeft(String sessionId, String identity, String sid, Instant createdAt);

  void clear(String sessionId);
}
