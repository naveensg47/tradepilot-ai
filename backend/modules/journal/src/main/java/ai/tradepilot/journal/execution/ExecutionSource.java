package ai.tradepilot.journal.execution;

import ai.tradepilot.common.exchange.ExchangeVenue;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Read-only access to the orders the execution report measures. */
public interface ExecutionSource {

  /**
   * The account's trades created since a moment, oldest first.
   *
   * @param userId account
   * @param venue which Delta account's trades (ADR-0153)
   * @param since earliest creation time; {@code null} for all time
   * @return trades
   */
  List<ExecutionTrade> trades(UUID userId, ExchangeVenue venue, Instant since);

  /**
   * The account's trading mode now (R10).
   *
   * @param userId account
   * @return {@code PAPER} or {@code EXCHANGE}; {@code PAPER} for an account never switched
   */
  default String mode(UUID userId) {
    return ExecutionQualityCalculator.EXCHANGE;
  }

  /**
   * Entries that filled since a moment from orders sent before it (R10): a delayed fill belongs to
   * the period its order was sent in, and this links it to the later period.
   *
   * @param userId account
   * @param venue which Delta account's trades (ADR-0153)
   * @param since period start; {@code null} (all time) has no earlier orders
   * @return how many
   */
  default int filledFromEarlier(UUID userId, ExchangeVenue venue, Instant since) {
    return 0;
  }
}
