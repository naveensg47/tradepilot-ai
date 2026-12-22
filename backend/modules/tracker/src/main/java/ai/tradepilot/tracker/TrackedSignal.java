package ai.tradepilot.tracker;

import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.SignalTracking;
import ai.tradepilot.signal.decision.TradeSignal;
import ai.tradepilot.signal.levels.TradeLevels;
import java.time.Instant;
import java.util.Objects;

/**
 * A signal as the tracker sees it: the plan and its tracking state. Immutable; every step makes a
 * new copy.
 *
 * @param decisionId id of the decision ({@code analysis_run.id}) that created the signal
 * @param symbol instrument
 * @param timeframe candle size of the decision
 * @param holdFrame chart for the holding limit, independent of the entry window
 * @param candleOpenTime open time of the candle the decision was about
 * @param direction long or short
 * @param levels entry, stop, targets and risk per unit
 * @param tracking current tracking state
 * @param checkedUntil time of the latest price applied; candle replay after downtime starts here
 */
public record TrackedSignal(
    long decisionId,
    String symbol,
    Timeframe timeframe,
    Timeframe holdFrame,
    Instant candleOpenTime,
    Direction direction,
    TradeLevels levels,
    SignalTracking tracking,
    Instant checkedUntil) {

  /** Rejects incomplete signals. */
  public TrackedSignal {
    Objects.requireNonNull(symbol, "symbol");
    Objects.requireNonNull(timeframe, "timeframe");
    Objects.requireNonNull(holdFrame, "holdFrame");
    Objects.requireNonNull(candleOpenTime, "candleOpenTime");
    Objects.requireNonNull(direction, "direction");
    Objects.requireNonNull(levels, "levels");
    Objects.requireNonNull(tracking, "tracking");
  }

  /**
   * Starts tracking a freshly stored decision.
   *
   * @param decision a stored decision with a signal
   * @return the tracked signal, checked until the decision time
   */
  public static TrackedSignal of(Decision decision) {
    TradeSignal signal = Objects.requireNonNull(decision.signal(), "decision has no signal");
    return new TrackedSignal(
        Objects.requireNonNull(decision.id(), "decision is not stored"),
        decision.symbol(),
        decision.timeframe(),
        signal.horizon() == null ? decision.timeframe() : signal.horizon().timeframe(),
        decision.candleOpenTime(),
        signal.direction(),
        signal.levels(),
        signal.tracking(),
        decision.decidedAt());
  }

  /**
   * @return when the signal's candle closed, which is when the plan becomes valid
   */
  public Instant signalTime() {
    return candleOpenTime.plus(timeframe.duration());
  }

  /**
   * @param settings tracker settings
   * @return the last moment the price may reach the entry
   */
  public Instant entryDeadline(TrackerSettings settings) {
    return signalTime().plus(timeframe.duration().multipliedBy(settings.entryWindowBars()));
  }

  /**
   * @param settings tracker settings
   * @return when an active paper trade is closed at the last price
   */
  public Instant timeStop(TrackerSettings settings) {
    return signalTime().plus(holdFrame.duration().multipliedBy(settings.maxHoldBars()));
  }

  /**
   * @param newTracking the new state
   * @param newCheckedUntil time of the latest price applied
   * @return a copy with the given state
   */
  public TrackedSignal with(SignalTracking newTracking, Instant newCheckedUntil) {
    return new TrackedSignal(
        decisionId,
        symbol,
        timeframe,
        holdFrame,
        candleOpenTime,
        direction,
        levels,
        newTracking,
        newCheckedUntil);
  }
}
