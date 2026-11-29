package org.ptit.meeting.modules.notification.scheduler;

import jakarta.annotation.PostConstruct;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ptit.meeting.config.ZaloProperties;
import org.ptit.meeting.integration.zalo.ZaloGateway;
import org.ptit.meeting.integration.zalo.dto.ZaloIncomingMessage;
import org.ptit.meeting.modules.notification.service.ZaloLinkService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Long Polling nhận tin nhắn từ Zalo Bot ở môi trường local dev (không cần ngrok).
 * Chỉ chạy khi application.zalo.enabled=true và application.zalo.mode=POLLING.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnExpression(
    "${application.zalo.enabled:false} and '${application.zalo.mode:POLLING}'.equalsIgnoreCase('POLLING')"
)
public class ZaloPollingScheduler {

  private final ZaloGateway zaloGateway;
  private final ZaloLinkService zaloLinkService;
  private final ZaloProperties properties;

  @PostConstruct
  void logStartup() {
    log.info("ZaloPollingScheduler active (intervalMs={}, timeoutSeconds={})",
        properties.getPollingIntervalMs(), properties.getPollingTimeoutSeconds());
  }

  @Scheduled(fixedDelayString = "${application.zalo.polling-interval-ms:4000}")
  public void pollIncomingMessages() {
    List<ZaloIncomingMessage> messages = zaloGateway.pollUpdates(
        properties.getPollingTimeoutSeconds()
    );
    for (ZaloIncomingMessage message : messages) {
      try {
        log.info("Received polled Zalo message: chatId={}, displayName={}",
            message.chatId(), message.displayName());
        zaloLinkService.handleIncomingMessage(message);
      } catch (Exception ex) {
        log.error("Failed to process polled Zalo message for chatId={}", message.chatId(), ex);
      }
    }
  }
}
