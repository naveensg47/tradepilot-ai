package ai.tradepilot.backtest.pastday;

import ai.tradepilot.indexes.PastChain;
import java.util.List;

/**
 * The options of a past day (ADR-0213).
 *
 * @param lot units in one lot
 * @param estimated whether the prices are worked out instead of traded ones
 * @param chains one per expiry, nearest first
 */
public record DayChain(int lot, boolean estimated, List<PastChain> chains) {

  /** Copies the list. */
  public DayChain {
    chains = List.copyOf(chains);
  }
}
