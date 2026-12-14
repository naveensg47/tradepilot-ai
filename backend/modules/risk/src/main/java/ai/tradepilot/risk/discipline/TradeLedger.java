package ai.tradepilot.risk.discipline;

import ai.tradepilot.common.domain.Direction;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Port: the trades an account has taken, as the discipline layer needs to count them. Phase 2b
 * implements it over the paper trades the autopilot would have taken (signals it allowed, followed
 * by the signal tracker); Phase 2c switches to managed trades on the exchange. The rules do not
 * change, only the source.
 */
public interface TradeLedger {

  /**
   * Equity of the account at a moment, from closed trades only.
   *
   * @param userId account owner
   * @param at the moment, typically the daily reset
   * @return equity in quote currency
   */
  BigDecimal equityAt(UUID userId, Instant at);

  /**
   * Profit or loss realised by trades closed since {@code since}.
   *
   * @param userId account owner
   * @param since lower bound, typically the daily reset
   * @return realised profit (negative for a loss)
   */
  BigDecimal realizedPnlSince(UUID userId, Instant since);

  /**
   * Number of trades entered since {@code since}.
   *
   * @param userId account owner
   * @param since lower bound, typically the daily reset
   * @return trade count
   */
  int entriesSince(UUID userId, Instant since);

  /**
   * The newest closed trades, newest first.
   *
   * @param userId account owner
   * @param limit maximum rows
   * @return closed trades
   */
  List<ClosedTrade> recentClosed(UUID userId, int limit);

  /**
   * Instruments with an open trade (or an entry waiting to fill).
   *
   * @param userId account owner
   * @return symbols, one per open trade
   */
  List<String> openSymbols(UUID userId);

  /**
   * Open trades (or entries waiting to fill) with their side and risk, for the shared risk cap
   * (ADR-0061). Ledgers that cannot tell return none, so the cap is then not applied.
   *
   * @param userId account owner
   * @return the trades
   */
  default List<OpenTrade> openTrades(UUID userId) {
    return List.of();
  }

  /**
   * An open trade as the shared risk cap needs it.
   *
   * @param symbol instrument
   * @param direction side
   * @param riskPct risk it was allowed, in percent of equity
   */
  record OpenTrade(String symbol, Direction direction, BigDecimal riskPct) {}

  /**
   * One closed trade.
   *
   * @param symbol instrument
   * @param closedAt when it closed
   * @param pnl realised profit (negative for a loss)
   * @param riskPct risk taken in percent of equity
   */
  record ClosedTrade(String symbol, Instant closedAt, BigDecimal pnl, BigDecimal riskPct) {

    /** Returns {@code true} for a losing trade. */
    public boolean isLoss() {
      return pnl.signum() < 0;
    }
  }
}
