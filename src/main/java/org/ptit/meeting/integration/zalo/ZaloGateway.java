package org.ptit.meeting.integration.zalo;

import java.util.List;
import org.ptit.meeting.integration.zalo.dto.ZaloIncomingMessage;
import org.ptit.meeting.integration.zalo.dto.ZaloSendResult;

/**
 * Giao diện chuẩn giao tiếp với Zalo Bot Platform (áp dụng Dependency Inversion).
 */
public interface ZaloGateway {

  // Gửi tin nhắn văn bản tới một phòng chat Zalo theo chatId.
  ZaloSendResult sendText(String chatId, String text);

  // Kéo danh sách tin nhắn mới qua Long Polling (chỉ dùng khi mode = POLLING).
  List<ZaloIncomingMessage> pollUpdates(long timeoutSeconds);
}
