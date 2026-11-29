package org.ptit.meeting.modules.notification.controller;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ptit.meeting.config.ZaloProperties;
import org.ptit.meeting.exception.BusinessException;
import org.ptit.meeting.integration.zalo.dto.ZaloWebhookPayload;
import org.ptit.meeting.modules.notification.constant.NotificationErrorConstants;
import org.ptit.meeting.modules.notification.service.ZaloLinkService;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Webhook nhận lệnh từ Zalo Bot Platform (chỉ kích hoạt khi application.zalo.mode=WEBHOOK).
 */
@Slf4j
@RestController
@RequestMapping("/api/v1/integrations/zalo")
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "application.zalo", name = "mode", havingValue = "WEBHOOK")
public class ZaloWebhookController {

  private static final String SECRET_HEADER = "X-Bot-Api-Secret-Token";

  private final ZaloProperties properties;
  private final ZaloLinkService zaloLinkService;

  @PostMapping("/webhook")
  public ResponseEntity<Void> receiveWebhook(
      @RequestHeader(value = SECRET_HEADER, required = false) String receivedSecret,
      @RequestBody ZaloWebhookPayload payload
  ) {
    verifyWebhookSecret(receivedSecret);
    zaloLinkService.handleIncomingMessage(payload.toIncomingMessage());
    return ResponseEntity.ok().build();
  }

  private void verifyWebhookSecret(String receivedSecret) {
    String expected = properties.getWebhookSecret();
    if (expected == null || expected.isBlank() || receivedSecret == null) {
      log.warn("Rejected Zalo webhook due to missing secret token");
      throw BusinessException.unauthorized(NotificationErrorConstants.ZALO_WEBHOOK_UNAUTHORIZED);
    }
    // So sánh hằng thời gian để chống tấn công Timing Attack.
    boolean matched = MessageDigest.isEqual(
        expected.getBytes(StandardCharsets.UTF_8),
        receivedSecret.getBytes(StandardCharsets.UTF_8)
    );
    if (!matched) {
      log.warn("Rejected Zalo webhook due to invalid secret token");
      throw BusinessException.unauthorized(NotificationErrorConstants.ZALO_WEBHOOK_UNAUTHORIZED);
    }
  }
}
