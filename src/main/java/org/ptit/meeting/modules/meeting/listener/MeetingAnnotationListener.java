package org.ptit.meeting.modules.meeting.listener;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ptit.meeting.integration.livekit.LiveKitGateway;
import org.ptit.meeting.modules.meeting.event.MeetingAnnotationChangedEvent;
import org.ptit.meeting.modules.meeting.event.MeetingWhiteboardChangedEvent;
import org.ptit.meeting.modules.meeting.event.MeetingRoomAccessChangedEvent;
import org.ptit.meeting.modules.meeting.service.MeetingAnnotationService;
import org.ptit.meeting.modules.meeting.service.MeetingWhiteboardService;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Slf4j
@Component
@RequiredArgsConstructor
public class MeetingAnnotationListener {
  private final LiveKitGateway liveKitGateway;
  private final ObjectMapper objectMapper;
  private final MeetingAnnotationService annotationService;
  private final MeetingWhiteboardService whiteboardService;

  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
  public void broadcast(MeetingAnnotationChangedEvent event) {
    broadcast(event.providerRoomName(), event.payload(), "meeting.annotation.v1");
  }

  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
  public void broadcast(MeetingWhiteboardChangedEvent event) {
    broadcast(event.providerRoomName(), event.payload(), "meeting.whiteboard.v1");
  }

  private void broadcast(String roomName, Object payload, String topic) {
    try {
      liveKitGateway.broadcastReliableData(roomName, objectMapper.writeValueAsBytes(payload), topic);
    } catch (JsonProcessingException | RuntimeException exception) {
      log.warn("Drawing delivery will recover from snapshot: roomName={}, topic={}", roomName, topic, exception);
    }
  }

  @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
  @Transactional(propagation = Propagation.REQUIRES_NEW)
  public void settingChanged(MeetingRoomAccessChangedEvent event) {
    try {
      annotationService.broadcastRoomSetting(event.roomId());
    } catch (RuntimeException exception) {
      log.warn("Annotation settings will recover on refresh: roomId={}", event.roomId(), exception);
    }
    try {
      whiteboardService.broadcastRoomSetting(event.roomId());
    } catch (RuntimeException exception) {
      log.warn("Whiteboard settings will recover on refresh: roomId={}", event.roomId(), exception);
    }
  }
}
