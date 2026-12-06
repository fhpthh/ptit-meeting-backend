package org.ptit.meeting.modules.meeting.service.impl;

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
import org.ptit.meeting.modules.meeting.dto.request.MeetingWhiteboardPageRequest;
import org.ptit.meeting.modules.meeting.dto.response.MeetingAnnotationObjectResponse;
import org.ptit.meeting.modules.meeting.dto.response.MeetingWhiteboardResponse.ChangeResponse;
import org.ptit.meeting.modules.meeting.dto.response.MeetingWhiteboardResponse.PresentationResponse;
import org.ptit.meeting.modules.meeting.dto.response.MeetingWhiteboardResponse;
import org.ptit.meeting.modules.meeting.entity.MeetingSession;
import org.ptit.meeting.modules.meeting.entity.MeetingWhiteboard;
import org.ptit.meeting.modules.meeting.event.MeetingWhiteboardChangedEvent;
import org.ptit.meeting.modules.meeting.repository.MeetingRuntimeSessionRepository;
import org.ptit.meeting.modules.meeting.repository.MeetingWhiteboardRepository;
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
  private final MeetingWhiteboardRepository whiteboardRepository;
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
    if (session.getPresentationSource() != MeetingPresentationSource.WHITEBOARD) {
      throw new BusinessException(StatusCode.CONFLICT, MeetingErrorConstants.WHITEBOARD_NOT_ACTIVE);
    }
    if (!canManage(access.role())) throw forbidden();
    drawingService.validateOperation(Surface.WHITEBOARD, request);
    if (request.epoch() != session.getWhiteboardEpoch()
        || request.presentationVersion() != session.getPresentationVersion()
        || request.pageNumber() != session.getWhiteboardActivePage()) {
      throw new BusinessException(StatusCode.CONFLICT, MeetingErrorConstants.WHITEBOARD_CONFLICT);
    }
    drawingService.rateLimit(Surface.WHITEBOARD, sessionId, userId);
    if (request.action() == MeetingAnnotationAction.CLEAR) {
      whiteboardRepository.deletePage(session.getPublicId(), session.getWhiteboardActivePage());
      session.setWhiteboardEpoch(session.getWhiteboardEpoch() + 1);
      session.setWhiteboardVersion(session.getWhiteboardVersion() + 1);
      return publish(session, "CLEAR", null);
    }

    MeetingWhiteboard stored = whiteboardRepository
        .findByRuntimeSessionIdAndObjectId(session.getPublicId(), request.objectId().toString()).orElse(null);
    if (stored != null && stored.getPageNumber() != session.getWhiteboardActivePage()) {
      throw new BusinessException(StatusCode.CONFLICT, MeetingErrorConstants.WHITEBOARD_CONFLICT);
    }
    MeetingAnnotationObjectResponse previous = stored == null ? null
        : drawingService.decode(Surface.WHITEBOARD, stored.getPayload(), MeetingAnnotationObjectResponse.class);
    MeetingAnnotationObjectResponse changed = drawingService.change(Surface.WHITEBOARD, request, previous,
        session.getWhiteboardVersion() + 1, userId, canManage(access.role()));
    // A retry must not increment either the object version or the board version.
    if (changed == previous) return event(session, request.action().name(), previous);
    if (stored == null) {
      if (whiteboardRepository.countByRuntimeSessionIdAndPageNumber(session.getPublicId(), session.getWhiteboardActivePage())
          >= MeetingDrawingService.MAX_OBJECTS) {
        throw BusinessException.invalidInput(MeetingErrorConstants.WHITEBOARD_LIMIT_EXCEEDED);
      }
      stored = new MeetingWhiteboard(session.getPublicId(), request.objectId().toString(), session.getWhiteboardActivePage());
    }
    session.setWhiteboardVersion(session.getWhiteboardVersion() + 1);
    ChangeResponse response = event(session, request.action().name(), changed);
    drawingService.checkPacket(Surface.WHITEBOARD, response);
    stored.setPayload(drawingService.encode(Surface.WHITEBOARD, changed));
    whiteboardRepository.save(stored);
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
    changePresentation(session, request.active()
        ? MeetingPresentationSource.WHITEBOARD : MeetingPresentationSource.NONE, null);
    return snapshot(access, null);
  }

  @Override
  @Transactional
  public MeetingWhiteboardResponse changePage(String sessionId, MeetingWhiteboardPageRequest request, Long userId) {
    Access access = drawingService.requireAccess(sessionId, userId);
    MeetingSession session = access.session();
    if (!canManage(access.role())) throw forbidden();
    if (request == null || request.expectedVersion() < 0) {
      throw BusinessException.invalidInput(MeetingErrorConstants.WHITEBOARD_INVALID);
    }
    if (access.session().getPresentationSource() != MeetingPresentationSource.WHITEBOARD) {
      throw new BusinessException(StatusCode.CONFLICT, MeetingErrorConstants.WHITEBOARD_NOT_ACTIVE);
    }
    if (request.expectedVersion() != session.getWhiteboardVersion()) {
      throw new BusinessException(StatusCode.CONFLICT, MeetingErrorConstants.WHITEBOARD_CONFLICT);
    }
    int page = request.pageNumber() == null ? session.getWhiteboardPageCount() + 1 : request.pageNumber();
    if (page < 1 || page > MAX_PAGES || page > session.getWhiteboardPageCount() + (request.pageNumber() == null ? 1 : 0)) {
      throw BusinessException.invalidInput(MeetingErrorConstants.WHITEBOARD_LIMIT_EXCEEDED);
    }
    if (page == session.getWhiteboardActivePage()) return snapshot(access, null);
    drawingService.rateLimit(Surface.WHITEBOARD, sessionId, userId);
    session.setWhiteboardPageCount(Math.max(page, session.getWhiteboardPageCount()));
    session.setWhiteboardActivePage(page);
    session.setWhiteboardEpoch(session.getWhiteboardEpoch() + 1);
    session.setWhiteboardVersion(session.getWhiteboardVersion() + 1);
    publish(access.session(), "PAGE", null);
    return snapshot(access, null);
  }

  @Override
  @Transactional(readOnly = true)
  public MeetingWhiteboardResponse.SavedResponse getSaved(String sessionId, int pageNumber, Long userId) {
    MeetingSession session = sessionRepository.findByPublicId(sessionId)
        .orElseThrow(() -> BusinessException.notExisted(MeetingErrorConstants.RUNTIME_SESSION_NOT_FOUND));
    authorizationService.requireRoomAccess(session.getMeetingRoomId(), userId);
    if (pageNumber < 1 || pageNumber > session.getWhiteboardPageCount()) {
      throw BusinessException.invalidInput(MeetingErrorConstants.WHITEBOARD_INVALID);
    }
    var summaries = whiteboardRepository.summarizePages(session.getPublicId()).stream()
        .collect(Collectors.toMap(MeetingWhiteboardRepository.PageSummary::getPageNumber, Function.identity()));
    var pages = IntStream.rangeClosed(1, session.getWhiteboardPageCount())
        .mapToObj(page -> new MeetingWhiteboardResponse.PageResponse(page,
            summaries.containsKey(page) ? summaries.get(page).getUpdatedAt() : null)).toList();
    return new MeetingWhiteboardResponse.SavedResponse(session.getMeetingRoomId(), session.getPublicId(),
        session.getWhiteboardVersion(), session.getWhiteboardPageCount(), pageNumber, pages,
        objects(session.getPublicId(), pageNumber).stream().filter(object -> !object.deleted()).toList());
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
    changePresentation(session, source, participantSid);
  }

  @Override
  @Transactional(readOnly = true)
  public void broadcastRoomSetting(String roomId) {
    for (MeetingSession session : sessionRepository.findAllByRoom_PublicIdAndStatus(roomId, SessionStatus.LIVE)) {
      liveKitGateway.broadcastReliableData(session.getProviderRoomName(), drawingService.encode(Surface.WHITEBOARD,
          event(session, "SETTINGS", null)).getBytes(StandardCharsets.UTF_8), "meeting.whiteboard.v1");
    }
  }

  private MeetingWhiteboardResponse snapshot(Access access, Long version) {
    MeetingSession session = access.session();
    var objects = version != null && version == session.getWhiteboardVersion() ? null
        : objects(session.getPublicId(), session.getWhiteboardActivePage());
    return new MeetingWhiteboardResponse(session.getMeetingRoomId(), access.session().getPublicId(), presentation(access.session()),
        session.getWhiteboardEpoch(), session.getWhiteboardVersion(),
        access.session().getPresentationSource() == MeetingPresentationSource.WHITEBOARD
            && canManage(access.role()), canManage(access.role()), objects,
        session.getWhiteboardActivePage(), session.getWhiteboardPageCount());
  }

  private List<MeetingAnnotationObjectResponse> objects(String sessionId, int pageNumber) {
    return whiteboardRepository.findAllByRuntimeSessionIdAndPageNumber(sessionId, pageNumber).stream()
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

  private void changePresentation(MeetingSession session,
      MeetingPresentationSource source, String participantSid) {
    session.setPresentationSource(source);
    session.setScreenShareSid(participantSid);
    session.setPresentationVersion(session.getPresentationVersion() + 1);
    publish(session, "PRESENTATION", null);
  }

  private PresentationResponse presentation(MeetingSession session) {
    return new PresentationResponse(session.getPresentationSource(), session.getScreenShareSid(), session.getPresentationVersion());
  }

  private ChangeResponse event(MeetingSession session, String type,
      MeetingAnnotationObjectResponse object) {
    return new ChangeResponse(session.getPublicId(), type, presentation(session), session.getWhiteboardEpoch(),
        session.getWhiteboardVersion(), object,
        session.getWhiteboardActivePage(), session.getWhiteboardPageCount());
  }

  private ChangeResponse publish(MeetingSession session, String type,
      MeetingAnnotationObjectResponse object) {
    ChangeResponse response = event(session, type, object);
    eventPublisher.publishEvent(new MeetingWhiteboardChangedEvent(session.getProviderRoomName(), response));
    return response;
  }

  private BusinessException forbidden() {
    return BusinessException.unauthorized(MeetingErrorConstants.WHITEBOARD_NOT_ALLOWED);
  }
}
