package ai.tradepilot.journal.funnel;

import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.journal.funnel.OpportunityFunnel.Count;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Read-only counts behind the opportunity funnel. */
public interface FunnelSource {

  /**
   * Counts one step per instrument.
   *
   * @param step which step
   * @param userId account, for the account's own steps (checks, orders, fills)
   * @param venue which Delta account's orders, fills and wins; the steps before an order are not
   *     stored per account and count both (ADR-0153)
   * @param since start of the period (inclusive)
   * @return count per symbol
   */
  Map<String, Integer> countBySymbol(
      FunnelStep step, UUID userId, ExchangeVenue venue, Instant since);

  /**
   * How trade-map ideas ended: their status, with chased ideas (dropped by the no-chase rule) as
   * {@code CHASED} instead of {@code EXPIRED}.
   *
   * @param since start of the period
   * @return counts, most frequent first
   */
  List<Count> ideaEnds(Instant since);

  /**
   * Skip reasons of ideas that reached their trigger but did not become a signal.
   *
   * @param since start of the period
   * @return counts, most frequent first
   */
  List<Count> firedButSkipped(Instant since);

  /**
   * Skip reasons of the AI's own reads.
   *
   * @param since start of the period
   * @param limit most reasons returned
   * @return counts, most frequent first
   */
  List<Count> readSkips(Instant since, int limit);

  /**
   * Veto codes of the account's refused pre-trade checks.
   *
   * @param userId account
   * @param since start of the period
   * @param limit most codes returned
   * @return counts, most frequent first
   */
  List<Count> vetoes(UUID userId, Instant since, int limit);
}
