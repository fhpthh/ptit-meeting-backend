package org.ptit.meeting.modules.meeting.service.impl;

import static org.ptit.meeting.modules.meeting.service.MeetingDrawingService.canDraw;
import static org.ptit.meeting.modules.meeting.service.MeetingDrawingService.canManage;

import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.ptit.meeting.common.constant.StatusCode;
import org.ptit.meeting.exception.BusinessException;
import org.ptit.meeting.integration.livekit.LiveKitGateway;
import org.ptit.meeting.integration.livekit.dto.LiveKitParticipantSnapshot;
import org.ptit.meeting.modules.meeting.constant.MeetingErrorConstants;
import org.ptit.meeting.modules.meeting.constant.enums.MeetingAnnotationAction;
import org.ptit.meeting.modules.meeting.constant.enums.MeetingPresentationSource;
import org.ptit.meeting.modules.meeting.constant.enums.SessionStatus;
import org.ptit.meeting.modules.meeting.dto.request.MeetingAnnotationOperationRequest;
import org.ptit.meeting.modules.meeting.dto.request.MeetingAnnotationSettingRequest;
import org.ptit.meeting.modules.meeting.dto.response.*;
import org.ptit.meeting.modules.meeting.entity.MeetingRoomSetting;
import org.ptit.meeting.modules.meeting.entity.MeetingSession;
import org.ptit.meeting.modules.meeting.event.MeetingAnnotationChangedEvent;
import org.ptit.meeting.modules.meeting.event.MeetingRoomAccessChangedEvent;
import org.ptit.meeting.modules.meeting.repository.MeetingRoomSettingRepository;
import org.ptit.meeting.modules.meeting.repository.MeetingRuntimeSessionRepository;
import org.ptit.meeting.modules.meeting.service.MeetingAnnotationService;
import org.ptit.meeting.modules.meeting.service.MeetingDrawingService.Access;
import org.ptit.meeting.modules.meeting.service.MeetingDrawingService.Surface;
import org.ptit.meeting.modules.meeting.service.MeetingDrawingService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MeetingAnnotationServiceImpl implements MeetingAnnotationService {

  private static final Duration STATE_TTL = Duration.ofHours(24);
  private static final DefaultRedisScript<Long> SAVE_SCRIPT = new DefaultRedisScript<>("""
      if ARGV[3] == '1' then redis.call('DEL', KEYS[2]) end
      if ARGV[4] ~= '' then redis.call('HSET', KEYS[2], ARGV[4], ARGV[5]) end
      redis.call('SET', KEYS[1], ARGV[1], 'EX', ARGV[2])
      redis.call('EXPIRE', KEYS[2], ARGV[2])
      return 1
      """, Long.class);

  private final MeetingRuntimeSessionRepository sessionRepository;
  private final MeetingRoomSettingRepository settingRepository;
  private final MeetingDrawingService drawingService;
  private final LiveKitGateway liveKitGateway;
  private final StringRedisTemplate redisTemplate;
  private final ApplicationEventPublisher eventPublisher;

  @Override
  @Transactional
  public MeetingAnnotationSnapshotResponse getSnapshot(
      String sessionId, String trackSid, String shareId, Long version, Long userId) {
    Access access = drawingService.requireAccess(sessionId, userId);
    requirePresenter(access, trackSid);
    State state = currentState(access, trackSid);
    List<MeetingAnnotationObjectResponse> objects = null;
    if (version == null || version != state.version() || !state.shareId().equals(shareId)) {
      try {
        objects = redisTemplate.<String, String>opsForHash().values(objectsKey(sessionId)).stream()
            .map(value -> read(value, MeetingAnnotationObjectResponse.class))
            .sorted(Comparator.comparingLong(MeetingAnnotationObjectResponse::order)).toList();
      } catch (DataAccessException exception) {
        throw unavailable();
      }
    }
    return new MeetingAnnotationSnapshotResponse(trackSid, state.shareId(), state.epoch(), state.version(),
        access.setting().isParticipantAnnotationEnabled(), canDraw(access.role(), access.setting().isParticipantAnnotationEnabled()), canManage(access.role()), objects);
  }

  @Override
  @Transactional
  public MeetingAnnotationEventResponse apply(
      String sessionId, MeetingAnnotationOperationRequest request, Long userId) {
    Access access = drawingService.requireAccess(sessionId, userId);
    if (!canDraw(access.role(), access.setting().isParticipantAnnotationEnabled())) {
      throw BusinessException.unauthorized(MeetingErrorConstants.ANNOTATION_NOT_ALLOWED);
    }
    if (request == null) throw invalid();
    var operation = request.drawingOperation();
    drawingService.validateOperation(Surface.ANNOTATION, operation);
    requirePresenter(access, request.trackSid());
    State state = currentState(access, request.trackSid());
    if (!state.shareId().equals(request.shareId()) || request.epoch() != state.epoch()) throw conflict();
    drawingService.rateLimit(Surface.ANNOTATION, sessionId, userId);

    if (request.action() == MeetingAnnotationAction.CLEAR) {
      if (!canManage(access.role())) {
        throw BusinessException.unauthorized(MeetingErrorConstants.ANNOTATION_NOT_ALLOWED);
      }
      State next = new State(state.trackSid(), state.presenterSid(), state.shareId(), state.epoch() + 1, state.version() + 1);
      // The session row lock serializes Redis changes with clear, source changes and session end.
      saveState(sessionId, next, null, true);
      return publish(access.session(), next, "CLEAR", null, null);
    }

    MeetingAnnotationObjectResponse previous = findObject(sessionId, request.objectId());
    MeetingAnnotationObjectResponse object = drawingService.change(Surface.ANNOTATION, operation, previous,
        state.version() + 1, userId, canManage(access.role()));
    if (object == previous) return event(access.session(), state, request.action().name(), previous, null);
    if (previous == null) {
      try {
        Long count = redisTemplate.opsForHash().size(objectsKey(sessionId));
        if (count != null && count >= MeetingDrawingService.MAX_OBJECTS) {
          throw BusinessException.invalidInput(MeetingErrorConstants.ANNOTATION_LIMIT_EXCEEDED);
        }
      } catch (DataAccessException exception) {
        throw unavailable();
      }
    }
    State next = new State(state.trackSid(), state.presenterSid(), state.shareId(), state.epoch(), state.version() + 1);
    MeetingAnnotationEventResponse response = event(access.session(), next, request.action().name(), object, null);
    drawingService.checkPacket(Surface.ANNOTATION, response);
    saveState(sessionId, next, object, false);
    eventPublisher.publishEvent(new MeetingAnnotationChangedEvent(access.session().getProviderRoomName(), response));
    return response;
  }

  @Override
  @Transactional
  public MeetingAnnotationSettingResponse getSetting(String sessionId, Long userId) {
    return new MeetingAnnotationSettingResponse(drawingService.requireAccess(sessionId, userId).setting().isParticipantAnnotationEnabled());
  }

  @Override
  @Transactional
  public MeetingAnnotationSettingResponse updateSetting(
      String sessionId, MeetingAnnotationSettingRequest request, Long userId) {
    Access access = drawingService.requireAccess(sessionId, userId);
    if (!canManage(access.role())) throw BusinessException.unauthorized(MeetingErrorConstants.ANNOTATION_NOT_ALLOWED);
    if (request == null || request.participantAnnotationEnabled() == null) throw invalid();
    access.setting().setParticipantAnnotationEnabled(request.participantAnnotationEnabled());
    settingRepository.save(access.setting());
    eventPublisher.publishEvent(new MeetingRoomAccessChangedEvent(access.session().getMeetingRoomId()));
    return new MeetingAnnotationSettingResponse(access.setting().isParticipantAnnotationEnabled());
  }

  @Override
  @Transactional
  public void clearForPresenter(String sessionId, String participantSid) {
    MeetingSession session = sessionRepository.findByPublicIdForUpdate(sessionId).orElse(null);
    if (session == null) return;
    State state = loadState(sessionId);
    if (state == null || !Objects.equals(state.presenterSid(), participantSid)) return;
    clearSession(sessionId);
    publish(session, new State(state.trackSid(), state.presenterSid(), state.shareId(), state.epoch() + 1, state.version() + 1),
        "STOP", null, null);
  }

  @Override
  public void clearSession(String sessionId) {
    try {
      redisTemplate.delete(List.of(stateKey(sessionId), objectsKey(sessionId)));
    } catch (DataAccessException exception) {
      throw unavailable();
    }
  }

  @Override
  @Transactional(readOnly = true)
  public void broadcastRoomSetting(String roomId) {
    MeetingRoomSetting setting = settingRepository.findByRoomId(roomId).orElse(null);
    if (setting == null) return;
    for (MeetingSession session : sessionRepository.findAllByRoom_PublicIdAndStatus(roomId, SessionStatus.LIVE)) {
      // Settings packets contain no user-specific authority; every write checks current DB access.
      liveKitGateway.broadcastReliableData(session.getProviderRoomName(), write(
          new MeetingAnnotationEventResponse(session.getPublicId(), null, null, 0, 0, "SETTINGS", null,
              setting.isParticipantAnnotationEnabled())).getBytes(java.nio.charset.StandardCharsets.UTF_8),
          "meeting.annotation.v1");
    }
  }

  private LiveKitParticipantSnapshot requirePresenter(Access access, String trackSid) {
    if (access.session().getPresentationSource() == MeetingPresentationSource.WHITEBOARD) {
      throw new BusinessException(StatusCode.CONFLICT, MeetingErrorConstants.ANNOTATION_SOURCE_CHANGED);
    }
    if (trackSid == null || trackSid.isBlank() || trackSid.length() > 100) throw invalid();
    return access.participants().stream()
        .filter(participant -> participant.publishSources().contains("screen_share"))
        .filter(participant -> participant.screenShareTrackSids().contains(trackSid))
        .findFirst().orElseThrow(() -> new BusinessException(StatusCode.CONFLICT, MeetingErrorConstants.ANNOTATION_SOURCE_CHANGED));
  }

  private State currentState(Access access, String trackSid) {
    String sessionId = access.session().getPublicId();
    State state = loadState(sessionId);
    if (state == null || !state.trackSid().equals(trackSid)) {
      State next = new State(trackSid, requirePresenter(access, trackSid).sid(), UUID.randomUUID().toString(), 0, 0);
      saveState(sessionId, next, null, true);
      return next;
    }
    return state;
  }

  private MeetingAnnotationObjectResponse findObject(String sessionId, UUID objectId) {
    try {
      String value = redisTemplate.<String, String>opsForHash().get(objectsKey(sessionId), objectId.toString());
      return value == null ? null : read(value, MeetingAnnotationObjectResponse.class);
    } catch (DataAccessException exception) {
      throw unavailable();
    }
  }

  private State loadState(String sessionId) {
    try {
      String value = redisTemplate.opsForValue().get(stateKey(sessionId));
      return value == null ? null : read(value, State.class);
    } catch (DataAccessException exception) {
      throw unavailable();
    }
  }

  private void saveState(String sessionId, State state, MeetingAnnotationObjectResponse object, boolean clear) {
    try {
      Long result = redisTemplate.execute(SAVE_SCRIPT, List.of(stateKey(sessionId), objectsKey(sessionId)),
          write(state), String.valueOf(STATE_TTL.toSeconds()), clear ? "1" : "0",
          object == null ? "" : object.id().toString(), object == null ? "" : write(object));
      if (result == null) throw unavailable();
    } catch (DataAccessException exception) {
      throw unavailable();
    }
  }

  private String write(Object value) {
    return drawingService.encode(Surface.ANNOTATION, value);
  }

  private <T> T read(String value, Class<T> type) {
    return drawingService.decode(Surface.ANNOTATION, value, type);
  }

  private MeetingAnnotationEventResponse event(MeetingSession session, State state, String type,
      MeetingAnnotationObjectResponse object, Boolean enabled) {
    return new MeetingAnnotationEventResponse(session.getPublicId(), state.trackSid(), state.shareId(), state.epoch(),
        state.version(), type, object, enabled);
  }

  private MeetingAnnotationEventResponse publish(MeetingSession session, State state, String type,
      MeetingAnnotationObjectResponse object, Boolean enabled) {
    MeetingAnnotationEventResponse response = event(session, state, type, object, enabled);
    eventPublisher.publishEvent(new MeetingAnnotationChangedEvent(session.getProviderRoomName(), response));
    return response;
  }

  private String stateKey(String sessionId) { return "meeting:annotation:{" + sessionId + "}:state"; }
  private String objectsKey(String sessionId) { return "meeting:annotation:{" + sessionId + "}:objects"; }
  private BusinessException invalid() { return BusinessException.invalidInput(MeetingErrorConstants.ANNOTATION_INVALID); }
  private BusinessException conflict() { return new BusinessException(StatusCode.CONFLICT, MeetingErrorConstants.ANNOTATION_CONFLICT); }
  private BusinessException unavailable() { return new BusinessException(StatusCode.ERROR_IN_BACKEND, MeetingErrorConstants.ANNOTATION_UNAVAILABLE); }

  private record State(String trackSid, String presenterSid, String shareId, long epoch, long version) { }
}
