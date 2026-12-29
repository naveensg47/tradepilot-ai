package ai.tradepilot.risk.discipline;

import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.risk.results.TradeResult;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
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
   * Whether {@link #equityAt} rests on a balance that was really read. Right after a start, before
   * the exchange answers, it is only an estimate, and nothing lasting may be decided from it.
   *
   * @param userId account owner
   * @return {@code false} while the balance is an estimate
   */
  default boolean equityKnown(UUID userId) {
    return true;
  }

  /**
   * Profit or loss realised by trades closed since {@code since}. Since IR-17 (ADR-0076) a ledger
   * that covers paper and real trades counts only the account's current mode, so paper results
   * never move the real daily loss limit or good day, and the reverse.
   *
   * @param userId account owner
   * @param since lower bound, typically the daily reset
   * @return realised profit (negative for a loss)
   */
  BigDecimal realizedPnlSince(UUID userId, Instant since);

  /**
   * The highest running total of profit realised since {@code since}, taking the closed trades in
   * the order they closed (IR-18). A good day counts as reached when this peak passed the level,
   * even if a later loss gave some back before the next evaluation, so the rule follows the
   * realised trades and not the moment the engine happened to look.
   *
   * <p>The default is today's total, which is the peak when there is a single trade; ledgers that
   * can order their trades override it.
   *
   * @param userId account owner
   * @param since lower bound, typically the daily reset
   * @return the peak running profit, zero or more
   */
  default BigDecimal peakRealizedPnlSince(UUID userId, Instant since) {
    return realizedPnlSince(userId, since).max(BigDecimal.ZERO);
  }

  /**
   * The lowest running total of profit realised since {@code since}, the mirror of {@link
   * #peakRealizedPnlSince}: a daily loss limit that was reached stays reached, even when a trade
   * that was still open wins some of it back (ADR-0053 amendment).
   *
   * @param userId account owner
   * @param since lower bound, typically the daily reset
   * @return the lowest running profit, zero or less
   */
  default BigDecimal lowestRealizedPnlSince(UUID userId, Instant since) {
    return realizedPnlSince(userId, since).min(BigDecimal.ZERO);
  }

  /**
   * Realised profit of each trade closed since {@code since}, in the order they closed, for the
   * drawdown brake (ADR-0110). Like {@link #realizedPnlSince}, a ledger that covers paper and real
   * trades counts only the account's current mode.
   *
   * <p>The default is none, so a ledger that cannot order its trades never starts Recovery mode.
   *
   * @param userId account owner
   * @param since lower bound, typically {@link DrawdownBrake#LOOKBACK} ago
   * @return profit per trade, oldest first
   */
  default List<BigDecimal> closedPnlsSince(UUID userId, Instant since) {
    return List.of();
  }

  /**
   * Number of trades entered since {@code since}.
   *
   * @param userId account owner
   * @param since lower bound, typically the daily reset
   * @return trade count
   */
  int entriesSince(UUID userId, Instant since);

  /**
   * The newest closed trades, newest first, for the losing streak and the size after a loss. The
   * sideways trial's trades are left out (ADR-0146): they are the smallest order the exchange
   * takes, so a loss there must not pause the other strategies, and a win there must not end their
   * losing streak. In money they count like any other trade ({@link #realizedPnlSince}).
   *
   * @param userId account owner
   * @param limit maximum rows
   * @return closed trades
   */
  List<ClosedTrade> recentClosed(UUID userId, int limit);

  /**
   * The newest closed multi-day trend trade, for the size of the next fixed-rule trade after a loss
   * (ADR-0149). How the AI's last trade ended says nothing about the trend rule, so its loss must
   * not shrink the rule's next trade.
   *
   * <p>The default is the newest closed trade of any kind, so a ledger that cannot tell them apart
   * keeps the stricter size.
   *
   * @param userId account owner
   * @return the trade, or empty when there is none yet
   */
  default Optional<ClosedTrade> lastTrendTrade(UUID userId) {
    return recentClosed(userId, 1).stream().findFirst();
  }

  /**
   * How a market's newest closed trades ended, newest first, for sizing by recent results
   * (ADR-0138). Like {@link #realizedPnlSince}, a ledger that covers paper and real trades counts
   * only the account's current mode. Trades of a fixed rule (ADR-0130) are left out: they were
   * tested at one size.
   *
   * <p>The default is none, so a ledger that cannot tell never shrinks a trade.
   *
   * @param userId account owner
   * @param symbol market
   * @param limit maximum rows
   * @return results, newest first
   */
  default List<TradeResult> recentResults(UUID userId, String symbol, int limit) {
    return List.of();
  }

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
   * @param riskPct risk taken in percent of equity, before any cut for the market's recent results
   *     (ADR-0138): a small loss in a weak market must not hold the next trade in a strong market
   *     to the weak market's size
   */
  record ClosedTrade(String symbol, Instant closedAt, BigDecimal pnl, BigDecimal riskPct) {

    /** Returns {@code true} for a losing trade. */
    public boolean isLoss() {
      return pnl.signum() < 0;
    }
  }
}
