package org.ptit.meeting.config;

import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Cấu hình tập trung cho tích hợp Zalo Bot Platform (đọc từ application.yml / .env).
 */
@Getter
@Setter
@Configuration
@ConfigurationProperties(prefix = "application.zalo")
public class ZaloProperties {

  public enum ReceiveMode {
    WEBHOOK,
    POLLING
  }

  // Bật/tắt toàn bộ tích hợp Zalo Bot (mặc định tắt để dev/test offline an toàn)
  private boolean enabled = false;
  private ReceiveMode mode = ReceiveMode.POLLING;
  private String apiBaseUrl = "https://bot-api.zaloplatforms.com";
  private String botToken = "";
  private String botUrl = "";
  private String webhookSecret = "";

  // Cấu hình mã OTP liên kết tài khoản trên Redis
  private int otpLength = 6;
  private long otpTtlSeconds = 300L;

  // Giới hạn thời gian kết nối và đọc HTTP tới Zalo API (ms)
  private int connectTimeoutMs = 3_000;
  private int readTimeoutMs = 5_000;

  // Chu kỳ và timeout cho Long Polling (chỉ dùng khi mode = POLLING)
  private long pollingIntervalMs = 1_000L;
  private long pollingTimeoutSeconds = 3L;

  // Giới hạn nội dung tin nhắn và chính sách thử gửi lại (retry)
  private int maxMessageLength = 800;
  private int maxRetryAttempts = 3;
  private long retryScanIntervalMs = 60_000L;
  private String retryLockKey = "lock:notification:zalo-delivery-retry";
  private long retryLockTtlMs = 55_000L;
  private int retryBatchSize = 100;
}
