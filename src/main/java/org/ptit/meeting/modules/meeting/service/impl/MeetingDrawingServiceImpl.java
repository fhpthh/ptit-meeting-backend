package org.ptit.meeting.modules.meeting.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.nio.charset.StandardCharsets;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.ptit.meeting.common.constant.StatusCode;
import org.ptit.meeting.exception.BusinessException;
import org.ptit.meeting.integration.livekit.LiveKitGateway;
import org.ptit.meeting.integration.livekit.LiveKitIntegrationException;
import org.ptit.meeting.integration.livekit.dto.LiveKitParticipantSnapshot;
import org.ptit.meeting.modules.auth.service.UserService;
import org.ptit.meeting.modules.meeting.constant.MeetingErrorConstants;
import org.ptit.meeting.modules.meeting.constant.enums.MeetingAnnotationAction;
import org.ptit.meeting.modules.meeting.constant.enums.MeetingAnnotationTool;
import org.ptit.meeting.modules.meeting.constant.enums.MeetingRuntimeSessionStatus;
import org.ptit.meeting.modules.meeting.constant.enums.RoomStatus;
import org.ptit.meeting.modules.meeting.dto.request.MeetingAnnotationObjectRequest;
import org.ptit.meeting.modules.meeting.dto.request.MeetingDrawingOperationRequest;
import org.ptit.meeting.modules.meeting.dto.response.MeetingAnnotationObjectResponse;
import org.ptit.meeting.modules.meeting.entity.MeetingRoomSetting;
import org.ptit.meeting.modules.meeting.entity.MeetingSession;
import org.ptit.meeting.modules.meeting.repository.MeetingRoomSettingRepository;
import org.ptit.meeting.modules.meeting.repository.MeetingRuntimeSessionRepository;
import org.ptit.meeting.modules.meeting.service.MeetingAuthorizationService;
import org.ptit.meeting.modules.meeting.service.MeetingDrawingService;
import org.ptit.meeting.modules.meeting.service.MeetingModerationService;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MeetingDrawingServiceImpl implements MeetingDrawingService {
  private static final DefaultRedisScript<Long> RATE_SCRIPT = new DefaultRedisScript<>("""
      local user = redis.call('INCR', KEYS[1])
      if user == 1 then redis.call('EXPIRE', KEYS[1], 1) end
      if user > tonumber(ARGV[1]) then return 0 end
      local room = redis.call('INCR', KEYS[2])
      if room == 1 then redis.call('EXPIRE', KEYS[2], 1) end
      if room > tonumber(ARGV[2]) then return 0 end
      return 1
      """, Long.class);

  private final MeetingRuntimeSessionRepository sessionRepository;
  private final MeetingRoomSettingRepository settingRepository;
  private final MeetingAuthorizationService authorizationService;
  private final MeetingModerationService moderationService;
  private final UserService userService;
  private final LiveKitGateway liveKitGateway;
  private final StringRedisTemplate redisTemplate;
  private final ObjectMapper objectMapper;

  @Override
  @Transactional
  public Access requireAccess(String sessionId, Long userId) {
    MeetingSession session = sessionRepository.findByPublicIdForUpdate(sessionId)
        .orElseThrow(() -> BusinessException.notExisted(MeetingErrorConstants.RUNTIME_SESSION_NOT_FOUND));
    var role = authorizationService.requireRoomAccess(session.getMeetingRoomId(), userId);
    if (session.getRuntimeStatus() != MeetingRuntimeSessionStatus.ACTIVE) {
      throw BusinessException.invalidInput(MeetingErrorConstants.RUNTIME_SESSION_NOT_ACTIVE);
    }
    if (session.getRoom().getStatus() != RoomStatus.ACTIVE) {
      throw BusinessException.unauthorized(MeetingErrorConstants.ACCESS_DENIED);
    }
    moderationService.requireNotBanned(sessionId, userId);
    userService.validateUserStatus(userService.getUserById(userId));
    List<LiveKitParticipantSnapshot> participants;
    try {
      participants = liveKitGateway.listParticipants(session.getProviderRoomName());
    } catch (LiveKitIntegrationException exception) {
      throw new BusinessException(StatusCode.ERROR_IN_BACKEND, MeetingErrorConstants.PROVIDER_UNAVAILABLE);
    }
    if (participants.stream().noneMatch(participant -> participant.identity().equals("user-" + userId))) {
      throw BusinessException.unauthorized(MeetingErrorConstants.ACCESS_DENIED);
    }
    // The session lock serializes its board; the room lock protects shared permission changes.
    MeetingRoomSetting setting = settingRepository.findByRoomIdForUpdate(session.getMeetingRoomId())
        .orElseThrow(() -> BusinessException.invalidInput(MeetingErrorConstants.SETTING_INVALID));
    return new Access(session, role, setting, participants);
  }

  @Override
  public void validateOperation(Surface surface, MeetingDrawingOperationRequest request) {
    if (request == null || request.operationId() == null || request.action() == null
        || request.epoch() < 0 || request.expectedVersion() < 0
        || request.action() != MeetingAnnotationAction.CLEAR && request.objectId() == null) {
      throw error(surface, StatusCode.INVALID_INPUT_DATA);
    }
  }

  @Override
  public MeetingAnnotationObjectResponse change(Surface surface, MeetingDrawingOperationRequest request,
      MeetingAnnotationObjectResponse previous, long order, Long userId, boolean canManage) {
    if (previous != null && !previous.createdByUserId().equals(userId) && !canManage) {
      throw error(surface, StatusCode.AUTHORIZATION_FAILED);
    }
    if (previous != null && request.operationId().equals(previous.lastOperationId())) return previous;
    if (request.expectedVersion() != (previous == null ? 0 : previous.version())) {
      throw error(surface, StatusCode.CONFLICT);
    }
    if (request.action() == MeetingAnnotationAction.DELETE) {
      if (previous == null) throw error(surface, StatusCode.CONFLICT);
      return new MeetingAnnotationObjectResponse(previous.id(), previous.tool(), previous.color(), previous.width(),
          previous.points(), previous.text(), previous.createdByUserId(), previous.version() + 1,
          previous.order(), true, request.operationId(), previous.breaks());
    }
    MeetingAnnotationObjectRequest input = request.object();
    validateObject(surface, input);
    return new MeetingAnnotationObjectResponse(request.objectId(), input.tool(), input.color(), input.width(),
        List.copyOf(input.points()), input.text(), previous == null ? userId : previous.createdByUserId(),
        request.expectedVersion() + 1, previous == null ? order : previous.order(), false, request.operationId(),
        input.breaks() == null ? List.of() : List.copyOf(input.breaks()));
  }

  private void validateObject(Surface surface, MeetingAnnotationObjectRequest object) {
    if (object == null || object.tool() == null || object.color() == null
        || !object.color().matches("^#[0-9a-fA-F]{6}$") || object.width() < 1 || object.width() > 12
        || object.points() == null || object.points().isEmpty() || object.points().size() > 256
        || object.points().stream().anyMatch(point -> point == null || !Double.isFinite(point.x())
            || !Double.isFinite(point.y()) || point.x() < 0 || point.x() > 1 || point.y() < 0 || point.y() > 1)
        || object.text() != null && object.text().length() > 500) {
      throw error(surface, StatusCode.INVALID_INPUT_DATA);
    }
    int points = object.points().size();
    if (object.breaks() != null) {
      int previous = 0;
      if (object.breaks().size() > 128
          || !object.breaks().isEmpty() && object.tool() != MeetingAnnotationTool.PEN
              && object.tool() != MeetingAnnotationTool.HIGHLIGHTER) {
        throw error(surface, StatusCode.INVALID_INPUT_DATA);
      }
      for (Integer index : object.breaks()) {
        if (index == null || index <= previous || index >= points) {
          throw error(surface, StatusCode.INVALID_INPUT_DATA);
        }
        previous = index;
      }
    }
    if (object.tool() == MeetingAnnotationTool.TEXT) {
      if (points != 1 || object.text() == null || object.text().isBlank()
          || object.text().codePoints().anyMatch(value -> Character.isISOControl(value) && value != '\n')) {
        throw error(surface, StatusCode.INVALID_INPUT_DATA);
      }
    } else if (object.tool() != MeetingAnnotationTool.PEN && object.tool() != MeetingAnnotationTool.HIGHLIGHTER && points != 2) {
      throw error(surface, StatusCode.INVALID_INPUT_DATA);
    }
  }

  @Override
  public void rateLimit(Surface surface, String sessionId, Long userId) {
    String prefix = "meeting:" + surface.name().toLowerCase(java.util.Locale.ROOT) + ":{" + sessionId + "}:rate:";
    try {
      Long allowed = redisTemplate.execute(RATE_SCRIPT, List.of(prefix + "user:" + userId, prefix + "session"), "20", "120");
      if (allowed == null) throw error(surface, StatusCode.ERROR_IN_BACKEND);
      if (allowed == 0) throw error(surface, StatusCode.RATE_LIMIT_EXCEEDED);
    } catch (DataAccessException exception) {
      throw error(surface, StatusCode.ERROR_IN_BACKEND);
    }
  }

  @Override
  public String encode(Surface surface, Object value) {
    try {
      return objectMapper.writeValueAsString(value);
    } catch (JsonProcessingException exception) {
      throw error(surface, StatusCode.ERROR_IN_BACKEND);
    }
  }

  @Override
  public <T> T decode(Surface surface, String value, Class<T> type) {
    try {
      return objectMapper.readValue(value, type);
    } catch (JsonProcessingException exception) {
      throw error(surface, StatusCode.ERROR_IN_BACKEND);
    }
  }

  @Override
  public void checkPacket(Surface surface, Object value) {
    if (encode(surface, value).getBytes(StandardCharsets.UTF_8).length > MAX_PACKET_BYTES) {
      throw error(surface, StatusCode.INVALID_INPUT_DATA);
    }
  }

  private BusinessException error(Surface surface, StatusCode status) {
    boolean annotation = surface == Surface.ANNOTATION;
    String key = switch (status) {
      case INVALID_INPUT_DATA -> annotation ? MeetingErrorConstants.ANNOTATION_INVALID : MeetingErrorConstants.WHITEBOARD_INVALID;
      case AUTHORIZATION_FAILED -> annotation ? MeetingErrorConstants.ANNOTATION_NOT_ALLOWED : MeetingErrorConstants.WHITEBOARD_NOT_ALLOWED;
      case CONFLICT -> annotation ? MeetingErrorConstants.ANNOTATION_CONFLICT : MeetingErrorConstants.WHITEBOARD_CONFLICT;
      case RATE_LIMIT_EXCEEDED -> annotation ? MeetingErrorConstants.ANNOTATION_RATE_LIMITED : MeetingErrorConstants.WHITEBOARD_RATE_LIMITED;
      case ERROR_IN_BACKEND -> annotation ? MeetingErrorConstants.ANNOTATION_UNAVAILABLE : MeetingErrorConstants.WHITEBOARD_UNAVAILABLE;
      default -> throw new IllegalArgumentException("Unsupported drawing status: " + status);
    };
    return new BusinessException(status, key);
  }
}
