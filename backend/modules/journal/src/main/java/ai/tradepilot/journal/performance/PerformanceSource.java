package ai.tradepilot.journal.performance;

import ai.tradepilot.common.exchange.ExchangeVenue;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Reads what the report is computed from. Read only. */
public interface PerformanceSource {

  /**
   * Closed trades that actually filled, oldest first.
   *
   * @param userId account id
   * @param venue which Delta account's trades (ADR-0153)
   * @param since only trades closed at or after this; null for all time
   * @return the trades
   */
  List<ClosedTrade> closedTrades(UUID userId, ExchangeVenue venue, Instant since);

  /**
   * The discipline record for a period. Rule bypasses and mismatches belong to trades, so they are
   * one Delta account's; blocked ideas and safety stops are not stored per account and count both.
   *
   * @param userId account id
   * @param venue which Delta account's trades (ADR-0153)
   * @param since start of the period; null for all time
   * @return counts of blocked ideas, rule bypasses, safety stops and mismatches
   */
  DisciplineRecord discipline(UUID userId, ExchangeVenue venue, Instant since);

  /**
   * When the first trade that filled was opened, which starts the go-live clock.
   *
   * @param userId account id
   * @param venue which Delta account's trades (ADR-0153)
   * @return the time, or empty when nothing has traded yet
   */
  Optional<Instant> firstTradeOpenedAt(UUID userId, ExchangeVenue venue);

  /**
   * The account's trading mode now (R10).
   *
   * @param userId account
   * @return {@code PAPER} or {@code EXCHANGE}
   */
  default String mode(UUID userId) {
    return "EXCHANGE";
  }
}
