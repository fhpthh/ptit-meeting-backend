package org.ptit.meeting.integration.zalo;

import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.ptit.meeting.integration.zalo.dto.ZaloIncomingMessage;
import org.ptit.meeting.integration.zalo.dto.ZaloSendResult;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Cài đặt dự phòng an toàn khi tắt tích hợp Zalo (Null Object Pattern).
 */
@Slf4j
@Component
@ConditionalOnProperty(
    prefix = "application.zalo",
    name = "enabled",
    havingValue = "false",
    matchIfMissing = true
)
public class DisabledZaloGateway implements ZaloGateway {

  @Override
  public ZaloSendResult sendText(String chatId, String text) {
    log.debug("Skipping Zalo sendText because Zalo integration is disabled (chatId={})", chatId);
    return ZaloSendResult.fail(false, "ZALO_DISABLED", "Zalo Bot integration is disabled");
  }

  @Override
  public List<ZaloIncomingMessage> pollUpdates(long timeoutSeconds) {
    return List.of();
  }
}
