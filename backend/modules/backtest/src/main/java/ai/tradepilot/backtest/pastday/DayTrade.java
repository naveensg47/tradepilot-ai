package ai.tradepilot.backtest.pastday;

import java.math.BigDecimal;
import java.time.Instant;

/**
 * One trade of a replayed day (ADR-0200).
 *
 * @param type {@code SCALP}, {@code INTRADAY} or {@code SWING}
 * @param strategy what it is based on, in plain words
 * @param side {@code BUY} or {@code SELL}
 * @param reason why it was opened
 * @param openedAt when it was opened
 * @param entry price at the start
 * @param stop price that ends it with a loss, or {@code null}
 * @param target price that ends it with a win, or {@code null}
 * @param closedAt when it ended, or {@code null} while it still runs
 * @param exit price at the end, or the last known one
 * @param ended why it ended, {@code OPEN} while it still runs
 * @param money result after costs, in the market's currency
 * @param risk money it could lose
 * @param options the options it was made of, or {@code null} for a trade in the market itself
 */
public record DayTrade(
    String type,
    String strategy,
    String side,
    String reason,
    Instant openedAt,
    double entry,
    Double stop,
    Double target,
    Instant closedAt,
    Double exit,
    String ended,
    BigDecimal money,
    BigDecimal risk,
    DayOptions options) {

  /** A trade in the market itself, without options. */
  public DayTrade(
      String type,
      String strategy,
      String side,
      String reason,
      Instant openedAt,
      double entry,
      Double stop,
      Double target,
      Instant closedAt,
      Double exit,
      String ended,
      BigDecimal money,
      BigDecimal risk) {
    this(
        type, strategy, side, reason, openedAt, entry, stop, target, closedAt, exit, ended, money,
        risk, null);
  }

  /**
   * The same trade with another reason for its end.
   *
   * @param why why it ended
   * @return the trade
   */
  DayTrade endedBy(String why) {
    return new DayTrade(
        type, strategy, side, reason, openedAt, entry, stop, target, closedAt, exit, why, money,
        risk, options);
  }
}
