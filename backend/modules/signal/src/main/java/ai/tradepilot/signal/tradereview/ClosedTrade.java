package ai.tradepilot.signal.tradereview;

import ai.tradepilot.common.domain.Direction;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * One finished trade, as the review reads it (ADR-0135). Prices are the real market's: a testnet
 * trade's prices are moved back by the gap stored at its entry (ADR-0113), so they fit the candles.
 *
 * @param id trade id
 * @param symbol instrument
 * @param direction buy or sell
 * @param setupType the setup it was based on, or {@code null}
 * @param tradeType scalp, intraday or swing, or {@code null}
 * @param openedAt when it was filled
 * @param closedAt when it ended
 * @param entry entry price
 * @param exit exit price of the last part
 * @param stop the stop it started with
 * @param target1 first target, or {@code null}
 * @param target1Hit whether the first target was reached while it was open
 * @param pnl result in dollars after fees
 * @param fees fees in dollars, or {@code null}
 * @param riskAmount dollars planned at risk, or {@code null}
 * @param exitReason what closed it, or {@code null}
 * @param summary what the AI wrote when it planned the trade, or {@code null}
 * @param reasoning its reasoning then, or {@code null}
 * @param invalidation what it said would prove it wrong, or {@code null}
 */
public record ClosedTrade(
    long id,
    String symbol,
    Direction direction,
    String setupType,
    String tradeType,
    Instant openedAt,
    Instant closedAt,
    BigDecimal entry,
    BigDecimal exit,
    BigDecimal stop,
    BigDecimal target1,
    boolean target1Hit,
    BigDecimal pnl,
    BigDecimal fees,
    BigDecimal riskAmount,
    String exitReason,
    String summary,
    String reasoning,
    String invalidation) {

  /**
   * How far a price lies in the trade's favour.
   *
   * @param from starting price
   * @param to the other price
   * @return points, negative when against the trade
   */
  public BigDecimal gain(BigDecimal from, BigDecimal to) {
    return to.subtract(from).multiply(BigDecimal.valueOf(direction.sign()));
  }

  /** Points between entry and exit. */
  public BigDecimal points() {
    return gain(entry, exit);
  }

  /** Whether it lost money after fees. */
  public boolean lost() {
    return pnl.signum() < 0;
  }

  /** Whether the stop it started with closed it. */
  public boolean stoppedOut() {
    return "STOP_LOSS".equals(exitReason);
  }
}
