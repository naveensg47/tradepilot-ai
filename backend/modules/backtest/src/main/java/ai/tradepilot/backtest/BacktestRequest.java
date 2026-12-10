package ai.tradepilot.backtest;

import ai.tradepilot.backtest.strategy.StrategyOverrides;
import java.math.BigDecimal;

/**
 * What the trader asks to test (ADR-0027). Everything but the symbol is optional.
 *
 * @param symbol a followed instrument
 * @param style trading style to test (SCALP, INTRADAY, SWING; ADR-0029); defaults to the
 *     instrument's current style
 * @param timeframe signal candle size; defaults to the style's own
 * @param days days to replay, ending now; defaults to {@code tradepilot.backtest.default-days}
 * @param source where ideas come from; defaults to {@link BacktestSource#CODE_RULES}
 * @param startingEquity opening balance; defaults to the signal reference balance
 * @param overrides "what if" changes to the live rules, or {@code null}
 */
public record BacktestRequest(
    String symbol,
    String style,
    String timeframe,
    Integer days,
    BacktestSource source,
    BigDecimal startingEquity,
    StrategyOverrides overrides) {}
