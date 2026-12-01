package org.ptit.meeting.modules.meeting.service.impl;

import static org.ptit.meeting.modules.meeting.service.MeetingDrawingService.canDraw;
import static org.ptit.meeting.modules.meeting.service.MeetingDrawingService.canManage;

import java.nio.charset.StandardCharsets;
import java.util.Comparator;
import java.util.Objects;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import org.ptit.meeting.common.constant.StatusCode;
import org.ptit.meeting.exception.BusinessException;
import org.ptit.meeting.integration.livekit.LiveKitGateway;
import org.ptit.meeting.integration.livekit.LiveKitIntegrationException;
import org.ptit.meeting.integration.livekit.dto.LiveKitParticipantSnapshot;
import org.ptit.meeting.modules.meeting.constant.MeetingErrorConstants;
import org.ptit.meeting.modules.meeting.constant.enums.MeetingAnnotationAction;
import org.ptit.meeting.modules.meeting.constant.enums.MeetingPresentationSource;
import org.ptit.meeting.modules.meeting.constant.enums.SessionStatus;
import org.ptit.meeting.modules.meeting.dto.request.MeetingDrawingOperationRequest;
import org.ptit.meeting.modules.meeting.dto.request.MeetingWhiteboardPresentationRequest;
import org.ptit.meeting.modules.meeting.dto.request.MeetingWhiteboardSettingRequest;
import org.ptit.meeting.modules.meeting.dto.request.MeetingWhiteboardPageRequest;
import org.ptit.meeting.modules.meeting.dto.response.MeetingAnnotationObjectResponse;
import org.ptit.meeting.modules.meeting.dto.response.MeetingWhiteboardResponse.ChangeResponse;
import org.ptit.meeting.modules.meeting.dto.response.MeetingWhiteboardResponse.PresentationResponse;
import org.ptit.meeting.modules.meeting.dto.response.MeetingWhiteboardResponse;
import org.ptit.meeting.modules.meeting.entity.MeetingRoomSetting;
import org.ptit.meeting.modules.meeting.entity.MeetingSession;
import org.ptit.meeting.modules.meeting.entity.MeetingWhiteboardObject;
import org.ptit.meeting.modules.meeting.event.MeetingRoomAccessChangedEvent;
import org.ptit.meeting.modules.meeting.event.MeetingWhiteboardChangedEvent;
import org.ptit.meeting.modules.meeting.repository.MeetingRoomSettingRepository;
import org.ptit.meeting.modules.meeting.repository.MeetingRuntimeSessionRepository;
import org.ptit.meeting.modules.meeting.repository.MeetingWhiteboardObjectRepository;
import org.ptit.meeting.modules.meeting.service.MeetingAnnotationService;
import org.ptit.meeting.modules.meeting.service.MeetingDrawingService.Access;
import org.ptit.meeting.modules.meeting.service.MeetingDrawingService.Surface;
import org.ptit.meeting.modules.meeting.service.MeetingDrawingService;
import org.ptit.meeting.modules.meeting.service.MeetingWhiteboardService;
import org.ptit.meeting.modules.meeting.service.MeetingAuthorizationService;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class MeetingWhiteboardServiceImpl implements MeetingWhiteboardService {
  private static final int MAX_PAGES = 100;
  private final MeetingDrawingService drawingService;
  private final MeetingAuthorizationService authorizationService;
  private final MeetingWhiteboardObjectRepository objectRepository;
  private final MeetingRoomSettingRepository settingRepository;
  private final MeetingRuntimeSessionRepository sessionRepository;
  private final MeetingAnnotationService annotationService;
  private final LiveKitGateway liveKitGateway;
  private final ApplicationEventPublisher eventPublisher;

  @Override
  @Transactional
  public MeetingWhiteboardResponse getSnapshot(String sessionId, Long version, Long userId) {
    Access access = drawingService.requireAccess(sessionId, userId);
    synchronizePresentation(access);
    return snapshot(access, version);
  }

  @Override
  @Transactional
  public ChangeResponse apply(String sessionId, MeetingDrawingOperationRequest request, Long userId) {
    Access access = drawingService.requireAccess(sessionId, userId);
    MeetingSession session = access.session();
    MeetingRoomSetting setting = access.setting();
    if (session.getPresentationSource() != MeetingPresentationSource.WHITEBOARD) {
      throw new BusinessException(StatusCode.CONFLICT, MeetingErrorConstants.WHITEBOARD_NOT_ACTIVE);
    }
    if (!canDraw(access.role(), setting.isParticipantWhiteboardEnabled())) throw forbidden();
    drawingService.validateOperation(Surface.WHITEBOARD, request);
    if (request.epoch() != setting.getWhiteboardEpoch()
        || request.presentationVersion() != session.getPresentationVersion()
        || request.pageNumber() != setting.getWhiteboardActivePage()) {
      throw new BusinessException(StatusCode.CONFLICT, MeetingErrorConstants.WHITEBOARD_CONFLICT);
    }
    drawingService.rateLimit(Surface.WHITEBOARD, sessionId, userId);
    if (request.action() == MeetingAnnotationAction.CLEAR) {
      if (!canManage(access.role())) throw forbidden();
      objectRepository.deletePage(setting.getRoomId(), setting.getWhiteboardActivePage());
      setting.setWhiteboardEpoch(setting.getWhiteboardEpoch() + 1);
      setting.setWhiteboardVersion(setting.getWhiteboardVersion() + 1);
      return publish(session, setting, "CLEAR", null);
    }

    MeetingWhiteboardObject stored = objectRepository
        .findByRoomIdAndObjectId(setting.getRoomId(), request.objectId().toString()).orElse(null);
    if (stored != null && stored.getPageNumber() != setting.getWhiteboardActivePage()) {
      throw new BusinessException(StatusCode.CONFLICT, MeetingErrorConstants.WHITEBOARD_CONFLICT);
    }
    MeetingAnnotationObjectResponse previous = stored == null ? null
        : drawingService.decode(Surface.WHITEBOARD, stored.getPayload(), MeetingAnnotationObjectResponse.class);
    MeetingAnnotationObjectResponse changed = drawingService.change(Surface.WHITEBOARD, request, previous,
        setting.getWhiteboardVersion() + 1, userId, canManage(access.role()));
    // A retry must not increment either the object version or the board version.
    if (changed == previous) return event(session, setting, request.action().name(), previous);
    if (stored == null) {
      if (objectRepository.countByRoomIdAndPageNumber(setting.getRoomId(), setting.getWhiteboardActivePage())
          >= MeetingDrawingService.MAX_OBJECTS) {
        throw BusinessException.invalidInput(MeetingErrorConstants.WHITEBOARD_LIMIT_EXCEEDED);
      }
      stored = new MeetingWhiteboardObject(setting.getRoomId(), request.objectId().toString(), setting.getWhiteboardActivePage());
    }
    setting.setWhiteboardVersion(setting.getWhiteboardVersion() + 1);
    ChangeResponse response = event(session, setting, request.action().name(), changed);
    drawingService.checkPacket(Surface.WHITEBOARD, response);
    stored.setPayload(drawingService.encode(Surface.WHITEBOARD, changed));
    objectRepository.save(stored);
    eventPublisher.publishEvent(new MeetingWhiteboardChangedEvent(session.getProviderRoomName(), response));
    return response;
  }

  @Override
  @Transactional
  public MeetingWhiteboardResponse present(String sessionId, MeetingWhiteboardPresentationRequest request, Long userId) {
    Access access = drawingService.requireAccess(sessionId, userId);
    if (!canManage(access.role())) throw forbidden();
    if (request == null || request.active() == null || request.expectedVersion() < 0) {
      throw BusinessException.invalidInput(MeetingErrorConstants.WHITEBOARD_INVALID);
    }
    synchronizePresentation(access);
    MeetingSession session = access.session();
    if (request.expectedVersion() != session.getPresentationVersion()) {
      throw new BusinessException(StatusCode.CONFLICT, MeetingErrorConstants.PRESENTATION_CONFLICT);
    }
    boolean active = session.getPresentationSource() == MeetingPresentationSource.WHITEBOARD;
    if (active == request.active()) return snapshot(access, null);
    drawingService.rateLimit(Surface.WHITEBOARD, sessionId, userId);
    if (request.active()) {
      if (session.getPresentationSource() == MeetingPresentationSource.SCREEN && !request.replaceScreenShare()) {
        throw new BusinessException(StatusCode.CONFLICT, MeetingErrorConstants.PRESENTATION_CONFIRM_REQUIRED);
      }
      try {
        for (LiveKitParticipantSnapshot participant : access.participants()) {
          if (hasScreenShare(participant)) {
            liveKitGateway.revokeScreenShare(session.getProviderRoomName(), participant);
          }
        }
      } catch (LiveKitIntegrationException exception) {
        throw new BusinessException(StatusCode.ERROR_IN_BACKEND, MeetingErrorConstants.PROVIDER_UNAVAILABLE);
      }
      annotationService.clearSession(sessionId);
    }
    changePresentation(session, access.setting(), request.active()
        ? MeetingPresentationSource.WHITEBOARD : MeetingPresentationSource.NONE, null);
    return snapshot(access, null);
  }

  @Override
  @Transactional
  public MeetingWhiteboardResponse updateSetting(String sessionId, MeetingWhiteboardSettingRequest request, Long userId) {
    Access access = drawingService.requireAccess(sessionId, userId);
    if (!canManage(access.role())) throw forbidden();
    if (request == null || request.participantWhiteboardEnabled() == null) {
      throw BusinessException.invalidInput(MeetingErrorConstants.WHITEBOARD_INVALID);
    }
    access.setting().setParticipantWhiteboardEnabled(request.participantWhiteboardEnabled());
    eventPublisher.publishEvent(new MeetingRoomAccessChangedEvent(access.setting().getRoomId()));
    return snapshot(access, access.setting().getWhiteboardVersion());
  }

  @Override
  @Transactional
  public MeetingWhiteboardResponse changePage(String sessionId, MeetingWhiteboardPageRequest request, Long userId) {
    Access access = drawingService.requireAccess(sessionId, userId);
    if (!canManage(access.role())) throw forbidden();
    MeetingRoomSetting setting = access.setting();
    if (request == null || request.expectedVersion() < 0) {
      throw BusinessException.invalidInput(MeetingErrorConstants.WHITEBOARD_INVALID);
    }
    if (access.session().getPresentationSource() != MeetingPresentationSource.WHITEBOARD) {
      throw new BusinessException(StatusCode.CONFLICT, MeetingErrorConstants.WHITEBOARD_NOT_ACTIVE);
    }
    if (request.expectedVersion() != setting.getWhiteboardVersion()) {
      throw new BusinessException(StatusCode.CONFLICT, MeetingErrorConstants.WHITEBOARD_CONFLICT);
    }
    int page = request.pageNumber() == null ? setting.getWhiteboardPageCount() + 1 : request.pageNumber();
    if (page < 1 || page > MAX_PAGES || page > setting.getWhiteboardPageCount() + (request.pageNumber() == null ? 1 : 0)) {
      throw BusinessException.invalidInput(MeetingErrorConstants.WHITEBOARD_LIMIT_EXCEEDED);
    }
    if (page == setting.getWhiteboardActivePage()) return snapshot(access, null);
    drawingService.rateLimit(Surface.WHITEBOARD, sessionId, userId);
    setting.setWhiteboardPageCount(Math.max(page, setting.getWhiteboardPageCount()));
    setting.setWhiteboardActivePage(page);
    setting.setWhiteboardEpoch(setting.getWhiteboardEpoch() + 1);
    setting.setWhiteboardVersion(setting.getWhiteboardVersion() + 1);
    publish(access.session(), setting, "PAGE", null);
    return snapshot(access, null);
  }

  @Override
  @Transactional(readOnly = true)
  public MeetingWhiteboardResponse.SavedResponse getSaved(String roomId, int pageNumber, Long userId) {
    authorizationService.requireRoomAccess(roomId, userId);
    MeetingRoomSetting setting = settingRepository.findByRoomId(roomId)
        .orElseThrow(() -> BusinessException.invalidInput(MeetingErrorConstants.SETTING_INVALID));
    if (pageNumber < 1 || pageNumber > setting.getWhiteboardPageCount()) {
      throw BusinessException.invalidInput(MeetingErrorConstants.WHITEBOARD_INVALID);
    }
    var summaries = objectRepository.summarizePages(roomId).stream()
        .collect(Collectors.toMap(MeetingWhiteboardObjectRepository.PageSummary::getPageNumber, Function.identity()));
    var pages = IntStream.rangeClosed(1, setting.getWhiteboardPageCount())
        .mapToObj(page -> new MeetingWhiteboardResponse.PageResponse(page,
            summaries.containsKey(page) ? summaries.get(page).getUpdatedAt() : null)).toList();
    return new MeetingWhiteboardResponse.SavedResponse(roomId, setting.getWhiteboardVersion(),
        setting.getWhiteboardPageCount(), pageNumber, pages,
        objects(roomId, pageNumber).stream().filter(object -> !object.deleted()).toList());
  }

  @Override
  @Transactional
  public void screenShareAcquired(MeetingSession session, String participantSid) {
    if (session.getPresentationSource() == MeetingPresentationSource.WHITEBOARD) {
      throw new BusinessException(StatusCode.CONFLICT, MeetingErrorConstants.PRESENTATION_WHITEBOARD_ACTIVE);
    }
    reconcileScreenShare(session, participantSid);
  }

  @Override
  @Transactional
  public void screenShareReleased(String sessionId, String participantSid) {
    MeetingSession session = sessionRepository.findByPublicIdForUpdate(sessionId).orElse(null);
    if (session == null || session.getPresentationSource() != MeetingPresentationSource.SCREEN
        || !Objects.equals(participantSid, session.getScreenShareSid())) return;
    reconcileScreenShare(session, null);
  }

  @Override
  @Transactional
  public void reconcileScreenShare(MeetingSession session, String participantSid) {
    // The caller holds the session lock; an old provider snapshot must not restore sharing over a board.
    if (session.getPresentationSource() == MeetingPresentationSource.WHITEBOARD) return;
    MeetingPresentationSource source = participantSid == null ? MeetingPresentationSource.NONE : MeetingPresentationSource.SCREEN;
    if (session.getPresentationSource() == source && Objects.equals(session.getScreenShareSid(), participantSid)) return;
    MeetingRoomSetting setting = settingRepository.findByRoomId(session.getMeetingRoomId())
        .orElseThrow(() -> BusinessException.invalidInput(MeetingErrorConstants.SETTING_INVALID));
    changePresentation(session, setting, source, participantSid);
  }

  @Override
  @Transactional(readOnly = true)
  public void broadcastRoomSetting(String roomId) {
    MeetingRoomSetting setting = settingRepository.findByRoomId(roomId).orElse(null);
    if (setting == null) return;
    for (MeetingSession session : sessionRepository.findAllByRoom_PublicIdAndStatus(roomId, SessionStatus.LIVE)) {
      liveKitGateway.broadcastReliableData(session.getProviderRoomName(), drawingService.encode(Surface.WHITEBOARD,
          event(session, setting, "SETTINGS", null)).getBytes(StandardCharsets.UTF_8), "meeting.whiteboard.v1");
    }
  }

  private MeetingWhiteboardResponse snapshot(Access access, Long version) {
    MeetingRoomSetting setting = access.setting();
    var objects = version != null && version == setting.getWhiteboardVersion() ? null
        : objects(setting.getRoomId(), setting.getWhiteboardActivePage());
    return new MeetingWhiteboardResponse(setting.getRoomId(), access.session().getPublicId(), presentation(access.session()),
        setting.getWhiteboardEpoch(), setting.getWhiteboardVersion(), setting.isParticipantWhiteboardEnabled(),
        access.session().getPresentationSource() == MeetingPresentationSource.WHITEBOARD
            && canDraw(access.role(), setting.isParticipantWhiteboardEnabled()), canManage(access.role()), objects,
        setting.getWhiteboardActivePage(), setting.getWhiteboardPageCount());
  }

  private List<MeetingAnnotationObjectResponse> objects(String roomId, int pageNumber) {
    return objectRepository.findAllByRoomIdAndPageNumber(roomId, pageNumber).stream()
        .map(object -> drawingService.decode(Surface.WHITEBOARD, object.getPayload(), MeetingAnnotationObjectResponse.class))
        .sorted(Comparator.comparingLong(MeetingAnnotationObjectResponse::order)).toList();
  }

  private void synchronizePresentation(Access access) {
    reconcileScreenShare(access.session(), access.participants().stream().filter(this::hasScreenShare)
        .sorted(Comparator.comparingLong(LiveKitParticipantSnapshot::joinedAt)
            .thenComparing(LiveKitParticipantSnapshot::identity))
        .map(LiveKitParticipantSnapshot::sid).findFirst().orElse(null));
  }

  private boolean hasScreenShare(LiveKitParticipantSnapshot participant) {
    return participant.publishSources().contains("screen_share") || !participant.screenShareTrackSids().isEmpty();
  }

  private void changePresentation(MeetingSession session, MeetingRoomSetting setting,
      MeetingPresentationSource source, String participantSid) {
    session.setPresentationSource(source);
    session.setScreenShareSid(participantSid);
    session.setPresentationVersion(session.getPresentationVersion() + 1);
    publish(session, setting, "PRESENTATION", null);
  }

  private PresentationResponse presentation(MeetingSession session) {
    return new PresentationResponse(session.getPresentationSource(), session.getScreenShareSid(), session.getPresentationVersion());
  }

  private ChangeResponse event(MeetingSession session, MeetingRoomSetting setting, String type,
      MeetingAnnotationObjectResponse object) {
    return new ChangeResponse(session.getPublicId(), type, presentation(session), setting.getWhiteboardEpoch(),
        setting.getWhiteboardVersion(), setting.isParticipantWhiteboardEnabled(), object,
        setting.getWhiteboardActivePage(), setting.getWhiteboardPageCount());
  }

  private ChangeResponse publish(MeetingSession session, MeetingRoomSetting setting, String type,
      MeetingAnnotationObjectResponse object) {
    ChangeResponse response = event(session, setting, type, object);
    eventPublisher.publishEvent(new MeetingWhiteboardChangedEvent(session.getProviderRoomName(), response));
    return response;
  }

  private BusinessException forbidden() {
    return BusinessException.unauthorized(MeetingErrorConstants.WHITEBOARD_NOT_ALLOWED);
  }
}
