package ai.tradepilot.risk.discipline;

import java.time.Instant;
import java.util.List;

/**
 * What the kill switch did, returned to the user (ADR-0020).
 *
 * @param killedAt when it was pressed
 * @param closedPositions positions closed, for example "BTCUSD long 3 contracts"
 * @param cancelledOrders orders cancelled, for example "BTCUSD order 9001"
 * @param failures anything that could not be done, in plain words; empty when all went well
 * @param resumeInfo how trading restarts, in plain words
 */
public record KillSummary(
    Instant killedAt,
    List<String> closedPositions,
    List<String> cancelledOrders,
    List<String> failures,
    String resumeInfo) {

  /** Copies the lists. */
  public KillSummary {
    closedPositions = List.copyOf(closedPositions);
    cancelledOrders = List.copyOf(cancelledOrders);
    failures = List.copyOf(failures);
  }
}
