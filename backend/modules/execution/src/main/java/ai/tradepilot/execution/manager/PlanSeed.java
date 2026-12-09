package ai.tradepilot.execution.manager;

import ai.tradepilot.common.domain.Timeframe;
import java.math.BigDecimal;

/**
 * The parts of a trade's signal the manager needs, read once when it first sees the trade open.
 *
 * @param timeframe candle size the signal was made on (time stop and trailing run on it)
 * @param target1 first target (1R)
 * @param atr average true range (14) of the signal candle, {@code null} when not recorded
 */
public record PlanSeed(Timeframe timeframe, BigDecimal target1, BigDecimal atr) {}
