package org.ptit.meeting.integration.zalo;

import java.util.List;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import org.ptit.meeting.config.ZaloProperties;
import org.ptit.meeting.integration.zalo.dto.ZaloIncomingMessage;
import org.ptit.meeting.integration.zalo.dto.ZaloSendResult;
import org.ptit.meeting.integration.zalo.dto.ZaloWebhookPayload;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;

/**
 * Cài đặt gọi HTTP thật tới Zalo Bot Platform (chỉ bật khi application.zalo.enabled=true).
 */
@Slf4j
@Component
@ConditionalOnProperty(prefix = "application.zalo", name = "enabled", havingValue = "true")
public class ZaloBotGatewayImpl implements ZaloGateway {

  private final RestClient zaloRestClient;
  private final ZaloProperties properties;

  public ZaloBotGatewayImpl(
      @Qualifier("zaloRestClient") RestClient zaloRestClient,
      ZaloProperties properties
  ) {
    this.zaloRestClient = zaloRestClient;
    this.properties = properties;
  }

  @Override
  public ZaloSendResult sendText(String chatId, String text) {
    try {
      Map<String, Object> body = Map.of("chat_id", chatId, "text", text);
      Map<String, Object> response = zaloRestClient.post()
          .uri(buildBotPath("sendMessage"))
          .body(body)
          .retrieve()
          .body(new ParameterizedTypeReference<>() {});
      return parseSendResponse(response);
    } catch (RestClientResponseException ex) {
      int status = ex.getStatusCode().value();
      // Chỉ đánh dấu retryable với lỗi quá tải (429) hoặc lỗi máy chủ tạm thời (5xx).
      boolean retryable = status == 429 || status >= 500;
      log.warn("Zalo sendMessage failed: status={}, chatId={}, retryable={}", status, chatId, retryable);
      return ZaloSendResult.fail(retryable, "HTTP_" + status, ex.getResponseBodyAsString());
    } catch (Exception ex) {
      log.warn("Zalo sendMessage network error for chatId={}: {}", chatId, ex.getMessage());
      return ZaloSendResult.fail(true, "NETWORK_ERROR", ex.getMessage());
    }
  }

  @Override
  public List<ZaloIncomingMessage> pollUpdates(long timeoutSeconds) {
    try {
      Map<String, Object> body = Map.of("timeout", String.valueOf(Math.max(1L, timeoutSeconds)));
      ZaloUpdatesEnvelope response = zaloRestClient.post()
          .uri(buildBotPath("getUpdates"))
          .body(body)
          .retrieve()
          .body(ZaloUpdatesEnvelope.class);
      if (response == null) {
        return List.of();
      }
      if (!Boolean.TRUE.equals(response.ok())) {
        // Mã 408 là bình thường khi hết thời gian chờ long-polling mà không có tin nhắn mới.
        if (!Integer.valueOf(408).equals(response.error_code())) {
          log.warn("Zalo getUpdates returned non-ok response: errorCode={}, description={}",
              response.error_code(), response.description());
        }
        return List.of();
      }
      if (response.result() == null) {
        return List.of();
      }
      ZaloIncomingMessage msg = response.result().toIncomingMessage();
      return msg != null && msg.hasTextCommand() ? List.of(msg) : List.of();
    } catch (RestClientResponseException ex) {
      // Mã 408 là bình thường khi hết timeout polling mà không có tin nhắn mới.
      if (ex.getStatusCode().value() != 408) {
        log.warn("Zalo getUpdates returned HTTP {}", ex.getStatusCode().value());
      }
      return List.of();
    } catch (Exception ex) {
      log.warn("Zalo getUpdates error: {}", ex.getMessage());
      return List.of();
    }
  }

  private String buildBotPath(String method) {
    return "/bot" + properties.getBotToken().trim() + "/" + method;
  }

  private ZaloSendResult parseSendResponse(Map<String, Object> response) {
    if (response == null || !Boolean.TRUE.equals(response.get("ok"))) {
      String description = response != null
          ? String.valueOf(response.get("description"))
          : "Empty response";
      log.warn("Zalo sendMessage returned non-ok response: {}", response);
      return ZaloSendResult.fail(false, "ZALO_API_ERROR", description);
    }
    String messageId = null;
    if (response.get("result") instanceof Map<?, ?> result && result.get("message_id") != null) {
      messageId = String.valueOf(result.get("message_id"));
    }
    log.info("Zalo sendMessage succeeded: messageId={}", messageId);
    return ZaloSendResult.ok(messageId);
  }

  private record ZaloUpdatesEnvelope(
      Boolean ok,
      Integer error_code,
      String description,
      ZaloWebhookPayload result
  ) {
  }
}
