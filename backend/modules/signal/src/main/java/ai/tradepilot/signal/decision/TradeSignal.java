package ai.tradepilot.signal.decision;

import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.risk.sizing.PositionSize;
import ai.tradepilot.signal.checklist.Checklist;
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
 * @param checklist pre-trade checklist score (Phase 2b, ADR-0020); {@code null} for signals made
 *     before it existed
 * @param strategy the adopted strategy the signal came from and its exit rules (ADR-0031); {@code
 *     null} when the trading style's own rules made it
 */
public record TradeSignal(
    Direction direction,
    SetupType setupType,
    int conviction,
    TradeLevels levels,
    PositionSize size,
    BigDecimal referenceEquity,
    SignalTracking tracking,
    Checklist checklist,
    StrategyPlan strategy) {

  /**
   * A plan made by the trading style's own rules, not an adopted strategy.
   *
   * @param direction long or short
   * @param setupType kind of setup
   * @param conviction AI conviction 1-5
   * @param levels entry, stop and targets
   * @param size position size
   * @param referenceEquity equity the size was computed for
   * @param tracking paper-trade tracking
   * @param checklist checklist score, or {@code null}
   */
  public TradeSignal(
      Direction direction,
      SetupType setupType,
      int conviction,
      TradeLevels levels,
      PositionSize size,
      BigDecimal referenceEquity,
      SignalTracking tracking,
      Checklist checklist) {
    this(
        direction, setupType, conviction, levels, size, referenceEquity, tracking, checklist, null);
  }

  /**
   * Returns a copy carrying the checklist score.
   *
   * @param scored the checklist
   * @return the same plan with the checklist
   */
  public TradeSignal withChecklist(Checklist scored) {
    return new TradeSignal(
        direction,
        setupType,
        conviction,
        levels,
        size,
        referenceEquity,
        tracking,
        scored,
        strategy);
  }

  /**
   * Returns a copy with other levels (the first target moved out to clear the costs, ADR-0044).
   *
   * @param moved the new levels
   * @return the same plan with those levels
   */
  public TradeSignal withLevels(TradeLevels moved) {
    return new TradeSignal(
        direction,
        setupType,
        conviction,
        moved,
        size,
        referenceEquity,
        tracking,
        checklist,
        strategy);
  }

  /**
   * Returns a copy that records the adopted strategy it came from.
   *
   * @param plan the strategy and its exit rules
   * @return the same plan with the strategy
   */
  public TradeSignal withStrategy(StrategyPlan plan) {
    return new TradeSignal(
        direction, setupType, conviction, levels, size, referenceEquity, tracking, checklist, plan);
  }
}
