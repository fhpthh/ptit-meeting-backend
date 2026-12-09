package org.ptit.meeting.integration.ai;

import org.ptit.meeting.integration.ai.dto.AiRuntimeStartCommand;
import org.ptit.meeting.integration.ai.dto.AiRuntimeView;

public interface AiRuntimeGateway {

  AiRuntimeView start(AiRuntimeStartCommand command);

  AiRuntimeView stop(String runtimeSessionId);

  AiRuntimeView status(String runtimeSessionId);

  default AiRuntimeView startOn(String workerId, AiRuntimeStartCommand command) {
    return start(command);
  }

  default AiRuntimeView stopOn(String workerId, String sessionId, long enableEpoch) {
    return stop(sessionId);
  }

  default AiRuntimeView statusOn(String workerId, String sessionId) {
    return status(sessionId);
  }
}
