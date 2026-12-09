package org.ptit.meeting.integration.ai;

import java.util.Map;
import org.ptit.meeting.integration.ai.dto.AiRuntimeStartCommand;
import org.ptit.meeting.integration.ai.dto.AiRuntimeView;

/** Routes commands using the durable assignment supplied by the AI business service. */
final class RoutedAiRuntimeGateway implements AiRuntimeGateway {
  private final AiRuntimeGateway defaultGateway;
  private final Map<String, AiRuntimeGateway> workers;

  RoutedAiRuntimeGateway(AiRuntimeGateway defaultGateway, Map<String, AiRuntimeGateway> workers) {
    this.defaultGateway = defaultGateway;
    this.workers = Map.copyOf(workers);
  }

  private AiRuntimeGateway worker(String workerId) {
    if (workerId == null || workerId.equals("default")) return defaultGateway;
    AiRuntimeGateway gateway = workers.get(workerId);
    if (gateway == null) throw new AiRuntimeIntegrationException("Assigned AI worker unavailable", null);
    return gateway;
  }

  public AiRuntimeView start(AiRuntimeStartCommand command) { return defaultGateway.start(command); }
  public AiRuntimeView stop(String id) { return defaultGateway.stop(id); }
  public AiRuntimeView status(String id) { return defaultGateway.status(id); }
  public AiRuntimeView startOn(String workerId, AiRuntimeStartCommand command) {
    return worker(workerId).start(command);
  }
  public AiRuntimeView stopOn(String workerId, String id, long epoch) {
    return worker(workerId).stopOn(workerId, id, epoch);
  }
  public AiRuntimeView statusOn(String workerId, String id) { return worker(workerId).status(id); }
}
