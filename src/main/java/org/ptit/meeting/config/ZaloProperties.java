package org.ptit.meeting.config;

public class ZaloProperties {

  private final boolean enabled = false;
  private final ReceiveMode mode = ReceiveMode.POLLING;
  private final String apiBaseUrl = "https://bot-api.zaloplatforms.com";
  private final String botToken = "";
  private final String botUrl = "";
  private final String webhookSecret = "";

  // OTP account linking
  private final int otpLength = 6;
  private final long otpTtlSeconds = 300L;

  // HTTP timeouts (ms)
  private final int connectTimeoutMs = 3_000;
  private final int readTimeoutMs = 5_000;
  // Polling settings (used when mode = POLLING)
  private final long pollingIntervalMs = 4_000L;
  private final long pollingTimeoutSeconds = 3L;

  // Message & retry policy
  private final int maxMessageLength = 800;
  private final int maxRetryAttempts = 3;
  private final long retryScanIntervalMs = 60_000L;
  private final String retryLockKey = "lock:notification:zalo-delivery-retry";
  private final long retryLockTtlMs = 55_000L;
  private final int retryBatchSize = 100;

  public enum ReceiveMode {
    WEBHOOK,
    POLLING,
  }

}
