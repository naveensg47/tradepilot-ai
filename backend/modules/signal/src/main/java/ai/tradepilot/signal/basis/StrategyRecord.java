package ai.tradepilot.signal.basis;

import ai.tradepilot.common.domain.TradingStyle;
import java.math.BigDecimal;

/**
 * What one strategy's own closed trades came to on one market and trade type (ADR-0139 amendment
 * 1). Real orders only, never backtest results.
 *
 * @param name the adopted strategy's own name, or the plain name of the setup the AI traded
 * @param source who found the trades
 * @param symbol market
 * @param style trade type, or {@code null} for old trades whose type cannot be told
 * @param trades closed trades
 * @param wins how many made money after fees
 * @param pnl their profit or loss together, after fees, in dollars
 */
public record StrategyRecord(
    String name,
    Source source,
    String symbol,
    TradingStyle style,
    int trades,
    int wins,
    BigDecimal pnl) {

  /** Who found a trade. */
  public enum Source {
    /** The AI, reading the market itself. */
    AI,
    /** A tested strategy the trader adopted. */
    ADOPTED,
    /** A fixed rule of the app, without the AI (ADR-0130). */
    FIXED_RULE
  }
}
