package org.ptit.meeting.integration.zalo.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * Payload JSON thô nhận từ Zalo Bot Platform (Webhook hoặc kết quả getUpdates).
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ZaloWebhookPayload(
    @JsonProperty("event_name") String eventName,
    @JsonProperty("message") MessagePayload message
) {

  @JsonIgnoreProperties(ignoreUnknown = true)
  public record MessagePayload(
      @JsonProperty("message_id") String messageId,
      @JsonProperty("text") String text,
      @JsonProperty("from") SenderPayload from,
      @JsonProperty("chat") ChatPayload chat
  ) {
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  public record SenderPayload(
      @JsonProperty("id") String id,
      @JsonProperty("display_name") String displayName
  ) {
  }

  @JsonIgnoreProperties(ignoreUnknown = true)
  public record ChatPayload(
      @JsonProperty("id") String id
  ) {
  }

  // Chuyển payload lồng nhau của Zalo sang DTO phẳng nội bộ để tầng nghiệp vụ dễ xử lý.
  public ZaloIncomingMessage toIncomingMessage() {
    if (message == null) {
      return null;
    }
    String chatId = message.chat() != null && message.chat().id() != null
        ? message.chat().id()
        : (message.from() != null ? message.from().id() : null);
    String displayName = message.from() != null ? message.from().displayName() : null;
    return new ZaloIncomingMessage(message.messageId(), chatId, displayName, message.text());
  }
}
