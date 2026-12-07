package ai.tradepilot.signal.decision;

import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.risk.sizing.PositionSize;
import ai.tradepilot.signal.levels.TradeLevels;
import java.math.BigDecimal;

/**
 * A trade plan ready for execution: direction from the AI, every number from code.
 *
 * <p><b>Table {@code signal}</b> (Flyway V5). Why it exists: one row per taken setup holds the
 * exact plan (entry, stop, targets, size) so the tracker, the autopilot (Phase 2c) and the journal
 * all work from the same numbers, and the user can see what was planned versus what happened.
 *
 * @param direction long or short
 * @param setupType kind of setup the AI recognised
 * @param conviction AI conviction 1-5
 * @param levels entry, stop and targets
 * @param size position size for the reference equity
 * @param referenceEquity equity the size was computed for
 * @param tracking how the paper trade has played out; {@link SignalTracking#created()} when new
 */
public record TradeSignal(
    Direction direction,
    SetupType setupType,
    int conviction,
    TradeLevels levels,
    PositionSize size,
    BigDecimal referenceEquity,
    SignalTracking tracking) {}
