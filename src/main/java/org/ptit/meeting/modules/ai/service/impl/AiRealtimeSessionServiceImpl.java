package org.ptit.meeting.modules.ai.service.impl;

import lombok.RequiredArgsConstructor;
import org.ptit.meeting.common.constant.StatusCode;
import org.ptit.meeting.config.AiRealtimeProperties;
import org.ptit.meeting.exception.BusinessException;
import org.ptit.meeting.integration.ai.AiRuntimeGateway;
import org.ptit.meeting.integration.ai.AiRuntimeIntegrationException;
import org.ptit.meeting.integration.ai.dto.AiRuntimeStartCommand;
import org.ptit.meeting.integration.ai.dto.AiRuntimeCourseContext;
import org.ptit.meeting.integration.ai.dto.AiRuntimeView;
import org.ptit.meeting.integration.livekit.LiveKitGateway;
import org.ptit.meeting.integration.livekit.dto.LiveKitJoinGrant;
import org.ptit.meeting.integration.livekit.dto.LiveKitTokenResult;
import org.ptit.meeting.modules.ai.constant.AiErrorConstants;
import org.ptit.meeting.modules.ai.dto.response.AiRealtimeSessionResponse;
import org.ptit.meeting.modules.ai.entity.AiRealtimeSession;
import org.ptit.meeting.modules.ai.repository.AiRealtimeSessionRepository;
import org.ptit.meeting.modules.ai.service.AiRealtimeSessionService;
import org.ptit.meeting.modules.meeting.constant.MeetingErrorConstants;
import org.ptit.meeting.modules.meeting.constant.enums.SessionStatus;
import org.ptit.meeting.modules.meeting.entity.MeetingSession;
import org.ptit.meeting.modules.meeting.repository.MeetingRuntimeSessionRepository;
import org.ptit.meeting.modules.meeting.service.MeetingAuthorizationService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.ptit.meeting.modules.timetable.service.ClassSectionSubjectService;

@Service
@RequiredArgsConstructor
public class AiRealtimeSessionServiceImpl implements AiRealtimeSessionService {

  private final AiRealtimeSessionRepository repository;
  private final MeetingRuntimeSessionRepository runtimeSessionRepository;
  private final MeetingAuthorizationService authorizationService;
  private final LiveKitGateway liveKitGateway;
  private final AiRealtimeProperties properties;
  private final AiRuntimeGateway gateway;
  private final ClassSectionSubjectService classSectionSubjectService;
  private final org.springframework.transaction.PlatformTransactionManager transactionManager;

  private <T> T transaction(java.util.function.Supplier<T> action) {
    var tx = new org.springframework.transaction.support.TransactionTemplate(transactionManager);
    tx.setPropagationBehavior(org.springframework.transaction.TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    return tx.execute(status -> action.get());
  }

  private AiRealtimeSession updateCurrent(String id, long epoch,
      java.util.function.Consumer<AiRealtimeSession> update) {
    return transaction(() -> {
      var current = findAiSession(id);
      if (current.getEnableEpoch() == epoch) update.accept(current);
      return repository.saveAndFlush(current);
    });
  }

  @Override
  @Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
  public AiRealtimeSessionResponse start(String runtimeSessionId, Long currentUserId) {
    requireEnabled();
    MeetingSession runtime = findRuntime(runtimeSessionId);
    authorizationService.requireRuntimeSessionHost(runtime.getMeetingRoomId(), currentUserId);
    if (runtime.getStatus() != SessionStatus.LIVE) {
      throw BusinessException.invalidInput(MeetingErrorConstants.RUNTIME_SESSION_NOT_ACTIVE);
    }
    AiRealtimeSession session = transaction(() -> {
      var current = repository.findForUpdate(runtimeSessionId)
          .orElseGet(() -> new AiRealtimeSession(runtimeSessionId, 1, currentUserId));
      if (current.getStatus() == org.ptit.meeting.modules.ai.constant.enums.AiRealtimeStatus.STOPPING) {
        throw unavailable();
      }
      if (current.getWorkerId() == null) current.assignWorker(selectWorker());
      if (current.getId() != null
          && current.getStatus() != org.ptit.meeting.modules.ai.constant.enums.AiRealtimeStatus.ACTIVE
          && current.getStatus() != org.ptit.meeting.modules.ai.constant.enums.AiRealtimeStatus.STARTING) {
        current.restart(current.getEnableEpoch() + 1, currentUserId);
      }
      return repository.saveAndFlush(current);
    });
    long observedEpoch = session.getEnableEpoch();
    try {
      AiRuntimeView existing = gateway.statusOn(session.getWorkerId(), runtimeSessionId);
      if (existing.enableEpoch() == observedEpoch && existing.ready() && "ACTIVE".equals(existing.state())) {
        return response(updateCurrent(runtimeSessionId, observedEpoch, current -> {
          if (current.getStatus() == org.ptit.meeting.modules.ai.constant.enums.AiRealtimeStatus.STARTING
              || current.getStatus() == org.ptit.meeting.modules.ai.constant.enums.AiRealtimeStatus.ACTIVE) {
            current.activate();
          }
        }));
      }
      throw unavailable(); // Do not start over an unknown/newer worker generation.
    } catch (AiRuntimeIntegrationException error) {
      if (!error.isNotFound()) throw unavailable();
      if (session.getStatus() == org.ptit.meeting.modules.ai.constant.enums.AiRealtimeStatus.ACTIVE) {
        session = updateCurrent(runtimeSessionId, observedEpoch,
            row -> row.restart(observedEpoch + 1, currentUserId));
      }
    }
    long epoch = session.getEnableEpoch();
    try {
      LiveKitTokenResult workerToken = liveKitGateway.createJoinToken(new LiveKitJoinGrant(
          runtime.getProviderRoomName(), "ai-worker-" + runtimeSessionId,
          "PTIT AI Caption Worker", workerMetadata(runtimeSessionId, epoch),
          true, false, false, false, true));
      gateway.startOn(session.getWorkerId(), new AiRuntimeStartCommand(
          1, runtimeSessionId, epoch, runtime.getProviderRoomName(), runtime.getMeetingRoomId(),
          "user-" + currentUserId, currentUserId.toString(), workerToken.websocketUrl(),
          workerToken.participantToken(),
          properties.getCallbackBaseUrl() + "/internal/v1/ai-realtime/final-captions",
          properties.getServiceSecret(), courseContext(runtime)));
      var current = updateCurrent(runtimeSessionId, epoch, row -> {
        if (row.getStatus() == org.ptit.meeting.modules.ai.constant.enums.AiRealtimeStatus.STARTING
            || row.getStatus() == org.ptit.meeting.modules.ai.constant.enums.AiRealtimeStatus.ACTIVE) {
          row.activate();
        }
      });
      if (current.getEnableEpoch() != epoch
          || current.getStatus() != org.ptit.meeting.modules.ai.constant.enums.AiRealtimeStatus.ACTIVE) {
        gateway.stopOn(session.getWorkerId(), runtimeSessionId, epoch);
      }
      return response(current);
    } catch (AiRuntimeIntegrationException exception) {
      updateCurrent(runtimeSessionId, epoch, row -> {
        if (row.getStatus() != org.ptit.meeting.modules.ai.constant.enums.AiRealtimeStatus.STOPPED) {
          row.fail("AI worker request failed");
        }
      });
      if (exception.isCapacityExceeded()) {
        throw new BusinessException(StatusCode.CONFLICT, AiErrorConstants.BUSY);
      }
      throw unavailable();
    }
  }

  @Override
  @Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
  public AiRealtimeSessionResponse stop(String runtimeSessionId, Long currentUserId) {
    requireEnabled();
    var runtime = findRuntime(runtimeSessionId);
    authorizationService.requireRuntimeSessionHost(runtime.getMeetingRoomId(), currentUserId);
    return stopOwned(runtimeSessionId);
  }

  private AiRealtimeSessionResponse stopOwned(String id) {
    var session = transaction(() -> {
      var current = findAiSession(id);
      if (current.getStatus() != org.ptit.meeting.modules.ai.constant.enums.AiRealtimeStatus.STOPPED) {
        current.beginStop();
      }
      return repository.saveAndFlush(current);
    });
    if (session.getStatus() == org.ptit.meeting.modules.ai.constant.enums.AiRealtimeStatus.STOPPED) {
      return response(session);
    }
    try {
      gateway.stopOn(session.getWorkerId(), id, session.getEnableEpoch());
    } catch (AiRuntimeIntegrationException error) {
      if (!error.isNotFound()) {
        updateCurrent(id, session.getEnableEpoch(), row -> row.fail("AI worker stop failed"));
        throw unavailable();
      }
    }
    return response(updateCurrent(id, session.getEnableEpoch(), AiRealtimeSession::stop));
  }

  @Override
  @Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
  public AiRealtimeSessionResponse status(String runtimeSessionId, Long currentUserId) {
    var runtime = findRuntime(runtimeSessionId);
    authorizationService.requireRoomAccess(runtime.getMeetingRoomId(), currentUserId);
    var session = transaction(() -> findAiSession(runtimeSessionId));
    if (session.getStatus() == org.ptit.meeting.modules.ai.constant.enums.AiRealtimeStatus.ACTIVE) {
      try {
        var view = gateway.statusOn(session.getWorkerId(), runtimeSessionId);
        if (view.enableEpoch() != session.getEnableEpoch() || !view.ready() || !"ACTIVE".equals(view.state())) {
          session = updateCurrent(runtimeSessionId, session.getEnableEpoch(), row -> row.fail("AI worker not ready"));
        }
      } catch (AiRuntimeIntegrationException error) {
        if (!error.isNotFound()) throw unavailable();
        session = updateCurrent(runtimeSessionId, session.getEnableEpoch(), AiRealtimeSession::stop);
      }
    }
    return response(session);
  }

  @Override
  @Transactional(propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
  public void stopAfterMeetingEnded(String runtimeSessionId) {
    if (repository.findByRuntimeSessionId(runtimeSessionId).isPresent()) stopOwned(runtimeSessionId);
  }

  private String selectWorker() {
    if (properties.getWorkers().isEmpty()) return "default";
    return properties.getWorkers().keySet().stream()
        .sorted().min(java.util.Comparator.comparingLong(id ->
            repository.countByWorkerIdAndStatusIn(id, java.util.List.of(
                org.ptit.meeting.modules.ai.constant.enums.AiRealtimeStatus.STARTING,
                org.ptit.meeting.modules.ai.constant.enums.AiRealtimeStatus.ACTIVE))))
        .orElseThrow(this::unavailable);
  }

  private void requireEnabled() {
    if (!properties.isEnabled()) throw BusinessException.invalidInput(AiErrorConstants.DISABLED);
  }

  private AiRuntimeCourseContext courseContext(MeetingSession runtime) {
    Long classSectionId = runtime.getRoom() == null ? null : runtime.getRoom().getClassSectionId();
    if (classSectionId == null) {
      return new AiRuntimeCourseContext("", "", properties.getTerminologyProfile(), 1);
    }
    return classSectionSubjectService.findSubject(classSectionId)
        .map(subject -> new AiRuntimeCourseContext(
            subject.code(), subject.name(),
            properties.getTerminologyProfiles().getOrDefault(
                subject.code(), properties.getTerminologyProfile()), 1))
        .orElseGet(() -> new AiRuntimeCourseContext("", "", properties.getTerminologyProfile(), 1));
  }

  private MeetingSession findRuntime(String id) {
    return runtimeSessionRepository.findByPublicId(id)
        .orElseThrow(() -> BusinessException.notExisted(MeetingErrorConstants.RUNTIME_SESSION_NOT_FOUND));
  }

  private AiRealtimeSession findAiSession(String id) {
    return repository.findForUpdate(id)
        .orElseThrow(() -> BusinessException.notExisted(AiErrorConstants.NOT_FOUND));
  }

  private BusinessException unavailable() {
    return new BusinessException(StatusCode.ERROR_IN_BACKEND, AiErrorConstants.UNAVAILABLE);
  }

  private String workerMetadata(String runtimeSessionId, long epoch) {
    return "{\"kind\":\"ai-caption-worker\",\"schemaVersion\":1,"
        + "\"runtimeSessionId\":\"" + runtimeSessionId + "\","
        + "\"enableEpoch\":" + epoch + "}";
  }

  private AiRealtimeSessionResponse response(AiRealtimeSession session) {
    return new AiRealtimeSessionResponse(
        session.getRuntimeSessionId(), session.getEnableEpoch(), session.getStatus(),
        session.getStartedAt(), session.getStoppedAt());
  }
}
