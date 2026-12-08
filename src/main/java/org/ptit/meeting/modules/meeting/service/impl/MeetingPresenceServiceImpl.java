package org.ptit.meeting.modules.meeting.service.impl;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ptit.meeting.exception.BusinessException;
import org.ptit.meeting.integration.livekit.LiveKitGateway;
import org.ptit.meeting.integration.livekit.dto.LiveKitParticipantSnapshot;
import org.ptit.meeting.modules.ai.service.AiWorkerAuthorizationService;
import org.ptit.meeting.modules.meeting.constant.MeetingErrorConstants;
import org.ptit.meeting.modules.meeting.entity.MeetingRoomSetting;
import org.ptit.meeting.modules.meeting.service.MeetingPresenceService;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;

@Slf4j
@Service
@RequiredArgsConstructor
public class MeetingPresenceServiceImpl implements MeetingPresenceService {

  private static final Duration SNAPSHOT_TTL = Duration.ofSeconds(60);
  private static final DefaultRedisScript<Long> CAPACITY = new DefaultRedisScript<>("""
      if not redis.call('HGET', KEYS[1], 'ready') then return -1 end
      if redis.call('HEXISTS', KEYS[1], 'p:' .. ARGV[1]) == 1 then return 1 end
      if tonumber(redis.call('HGET', KEYS[1], 'count')) < tonumber(ARGV[2]) then return 1 end
      return 0
      """, Long.class);
  private static final DefaultRedisScript<Long> INITIALIZE = new DefaultRedisScript<>("""
      if redis.call('HGET', KEYS[1], 'ready') then return 0 end
      if (redis.call('HGET', KEYS[1], 'revision') or '0') ~= ARGV[1] then return 0 end
      redis.call('HSET', KEYS[1], 'ready', '1', 'count', (#ARGV - 2) / 3)
      for i = 3, #ARGV, 3 do
        redis.call('HSET', KEYS[1], 'p:' .. ARGV[i], ARGV[i+1], 't:' .. ARGV[i], ARGV[i+2])
      end
      redis.call('PEXPIRE', KEYS[1], ARGV[2])
      return 1
      """, Long.class);
  private static final DefaultRedisScript<Long> CONNECTION_EVENT = new DefaultRedisScript<>("""
      redis.call('HINCRBY', KEYS[1], 'revision', 1)
      if not redis.call('HGET', KEYS[1], 'ready') then
        redis.call('PEXPIRE', KEYS[1], ARGV[5])
        return 0
      end
      local field = 'p:' .. ARGV[2]
      local previous = redis.call('HGET', KEYS[1], field)
      if ARGV[1] == 'join' then
        if redis.call('HEXISTS', KEYS[1], 'left:' .. ARGV[3]) == 1 then return 0 end
        local timestamp = tonumber(redis.call('HGET', KEYS[1], 't:' .. ARGV[2]) or '0')
        if tonumber(ARGV[4]) < timestamp then return 0 end
        if previous and previous ~= ARGV[3] then
          redis.call('HSET', KEYS[1], 'left:' .. previous, '1')
        end
        redis.call('HSET', KEYS[1], field, ARGV[3], 't:' .. ARGV[2], ARGV[4])
        if not previous then redis.call('HINCRBY', KEYS[1], 'count', 1) end
      else
        redis.call('HSET', KEYS[1], 'left:' .. ARGV[3], '1')
        if previous == ARGV[3] then
          redis.call('HDEL', KEYS[1], field)
          redis.call('HINCRBY', KEYS[1], 'count', -1)
        end
      end
      return 1
      """, Long.class);

  private final StringRedisTemplate redis;
  private final LiveKitGateway liveKitGateway;
  private final AiWorkerAuthorizationService aiWorkerAuthorizationService;
  private final Object[] initializationLocks = new Object[64];

  {
    Arrays.setAll(initializationLocks, index -> new Object());
  }

  @Override
  public void requireCapacity(String sessionId, String roomName, String identity,
      int maxParticipants) {
    String key = key(sessionId);
    try {
      Long available = capacity(key, identity, maxParticipants);
      if (available != null && available >= 0) {
        if (available == 0) {
          requireProviderCapacity(sessionId, roomName, identity, maxParticipants);
        }
        return;
      }
      // Share one initial provider snapshot between simultaneous joins on this node.
      synchronized (initializationLocks[Math.floorMod(sessionId.hashCode(), initializationLocks.length)]) {
        available = capacity(key, identity, maxParticipants);
        if (available != null && available >= 0) {
          if (available == 0) {
            requireProviderCapacity(sessionId, roomName, identity, maxParticipants);
          }
          return;
        }
        Object revision = redis.opsForHash().get(key, "revision");
        List<LiveKitParticipantSnapshot> participants = providerParticipants(sessionId, roomName);
        List<String> arguments = new ArrayList<>();
        arguments.add(revision == null ? "0" : revision.toString());
        arguments.add(Long.toString(SNAPSHOT_TTL.toMillis()));
        for (LiveKitParticipantSnapshot participant : participants) {
          arguments.add(participant.identity());
          arguments.add(participant.sid());
          arguments.add(Long.toString(participant.joinedAt()));
        }
        // A webhook arriving during the RPC makes this snapshot unsuitable for caching.
        redis.execute(INITIALIZE, List.of(key), arguments.toArray());
        requireAvailable(withinCapacity(participants, identity, maxParticipants), maxParticipants);
      }
    } catch (DataAccessException exception) {
      log.warn("Meeting presence cache unavailable; checking LiveKit: sessionId={}", sessionId);
      requireAvailable(withinCapacity(providerParticipants(sessionId, roomName), identity,
          maxParticipants), maxParticipants);
    }
  }

  private Long capacity(String key, String identity, int maximum) {
    return redis.execute(CAPACITY, List.of(key), identity, Integer.toString(maximum));
  }

  private void requireProviderCapacity(String sessionId, String roomName, String identity, int maximum) {
    // A delayed/missing leave webhook must not turn a stale full snapshot into a rejection.
    clear(sessionId);
    requireAvailable(withinCapacity(providerParticipants(sessionId, roomName), identity, maximum), maximum);
  }

  private List<LiveKitParticipantSnapshot> providerParticipants(String sessionId, String roomName) {
    liveKitGateway.ensureRoom(roomName, MeetingRoomSetting.MAX_PARTICIPANTS);
    return liveKitGateway.listParticipants(roomName).stream()
        .filter(participant -> !aiWorkerAuthorizationService.isAuthorized(sessionId, participant))
        .toList();
  }

  private boolean withinCapacity(List<LiveKitParticipantSnapshot> participants, String identity,
      int maximum) {
    return participants.size() < maximum
        || participants.stream().anyMatch(participant -> identity.equals(participant.identity()));
  }

  private void requireAvailable(boolean available, int maximum) {
    if (!available) {
      throw BusinessException.invalidInput(MeetingErrorConstants.ROOM_FULL, maximum);
    }
  }

  @Override
  public void participantJoined(String sessionId, String identity, String sid, Instant createdAt) {
    update(sessionId, "join", identity, sid, createdAt);
  }

  @Override
  public void participantLeft(String sessionId, String identity, String sid, Instant createdAt) {
    update(sessionId, "leave", identity, sid, createdAt);
  }

  private void update(String sessionId, String event, String identity, String sid, Instant createdAt) {
    try {
      redis.execute(CONNECTION_EVENT, List.of(key(sessionId)), event, identity, sid,
          Long.toString(createdAt.getEpochSecond()), Long.toString(SNAPSHOT_TTL.toMillis()));
    } catch (DataAccessException exception) {
      log.warn("Unable to update meeting presence; discarding snapshot: sessionId={}", sessionId);
      clear(sessionId);
    }
  }

  @Override
  public void clear(String sessionId) {
    try {
      redis.delete(key(sessionId));
    } catch (DataAccessException exception) {
      log.warn("Unable to clear meeting presence; snapshot will expire: sessionId={}", sessionId);
    }
  }

  private String key(String sessionId) {
    return "meeting:presence:v1:" + sessionId;
  }
}
