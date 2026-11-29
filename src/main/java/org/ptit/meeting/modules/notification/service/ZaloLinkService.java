package org.ptit.meeting.modules.notification.service;

import org.ptit.meeting.integration.zalo.dto.ZaloIncomingMessage;
import org.ptit.meeting.modules.notification.dto.response.ZaloLinkCodeResponse;
import org.ptit.meeting.modules.notification.dto.response.ZaloLinkStatusResponse;

/**
 * Nghiệp vụ liên kết tài khoản Zalo bằng OTP và xử lý lệnh từ Bot.
 */
public interface ZaloLinkService {

  ZaloLinkStatusResponse getLinkStatus(Long userId);

  ZaloLinkCodeResponse generateLinkCode(Long userId);

  void unlinkByUser(Long userId);

  void handleIncomingMessage(ZaloIncomingMessage message);
}
