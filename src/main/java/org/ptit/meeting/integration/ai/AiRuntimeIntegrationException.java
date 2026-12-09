package org.ptit.meeting.integration.ai;

public class AiRuntimeIntegrationException extends RuntimeException {

  private final Integer httpStatus;
  private final boolean capacityExceeded;

  public AiRuntimeIntegrationException(String message, Throwable cause) {
    this(message, cause, null);
  }

  public AiRuntimeIntegrationException(String message, Throwable cause, Integer httpStatus) {
    this(message, cause, httpStatus, false);
  }

  public AiRuntimeIntegrationException(String message, Throwable cause, Integer httpStatus,
      boolean capacityExceeded) {
    super(message, cause);
    this.httpStatus = httpStatus;
    this.capacityExceeded = capacityExceeded;
  }

  public boolean isCapacityExceeded() { return capacityExceeded; }

  public boolean isNotFound() {
    return Integer.valueOf(404).equals(httpStatus);
  }
}
