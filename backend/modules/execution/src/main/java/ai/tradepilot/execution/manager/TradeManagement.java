package ai.tradepilot.execution.manager;

import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.execution.trade.ExitReason;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;

/**
 * Where one open real trade stands in the trade manager's plan (ADR-0026).
 *
 * <p><b>Table {@code trade_management}</b> (Flyway V13). Why it exists: an open trade is managed
 * after its entry fills (partial exit at target 1, stop to break-even, trailing stop, time stop,
 * early exit, close by hand). This row holds where each open trade stands in that plan and the stop
 * it has on the exchange now, so a restart picks up exactly where it left off and the Positions
 * page can show the next step. It is a table of its own so the manager and reconciliation never
 * overwrite each other's columns.
 *
 * @param tradeId the trade
 * @param timeframe candle size of the signal; the time stop and the trailing stop run on it
 * @param target1 first target (1R)
 * @param target2 second target: the next part is banked there and the stop locked at target 1
 *     (ADR-0041); {@code null} when the signal had none or for an adopted strategy
 * @param atr average true range of the signal candle; the trailing distance is a multiple of it
 * @param plan which exit rules apply: standard, or an adopted strategy's fixed exits (ADR-0031);
 *     for {@link ExitPlan#FIXED_BREAK_EVEN} {@code target1} is the break-even trigger
 * @param stage where the trade stands
 * @param stopNow stop-loss trigger price on the exchange now
 * @param openContracts contracts still open
 * @param bestPrice most favourable price seen since entry
 * @param partialContracts contracts taken off so far at targets 1 and 2 (0 when none)
 * @param target1HitAt when the price first reached target 1, {@code null} before
 * @param target2HitAt when the price first reached target 2, {@code null} before
 * @param timeStopAt the trade is closed at this time if target 1 has not been reached; {@code null}
 *     when time stops are off (ADR-0116)
 * @param pendingClientId client order id of a manager order whose answer was lost
 * @param pendingKind what that order was for
 * @param pendingSince when it was sent
 * @param exitReason why the manager is closing the trade, {@code null} when it is not
 * @param exitAttempts closing orders sent so far
 * @param updatedAt last change
 * @param runnerSince when the last part of a scalp became a swing (ADR-0121), {@code null} when it
 *     did not
 * @param runnerTarget that swing's final target, replacing the trade's take-profit; {@code null}
 *     when it is not a runner
 */
public record TradeManagement(
    long tradeId,
    Timeframe timeframe,
    BigDecimal target1,
    BigDecimal target2,
    BigDecimal atr,
    ExitPlan plan,
    ManagementStage stage,
    BigDecimal stopNow,
    long openContracts,
    BigDecimal bestPrice,
    long partialContracts,
    Instant target1HitAt,
    Instant target2HitAt,
    Instant timeStopAt,
    String pendingClientId,
    PendingKind pendingKind,
    Instant pendingSince,
    ExitReason exitReason,
    int exitAttempts,
    Instant updatedAt,
    Instant runnerSince,
    BigDecimal runnerTarget) {

  /** Requires the plan. */
  public TradeManagement {
    Objects.requireNonNull(timeframe, "timeframe");
    Objects.requireNonNull(target1, "target1");
    Objects.requireNonNull(atr, "atr");
    Objects.requireNonNull(plan, "plan");
    Objects.requireNonNull(stage, "stage");
    Objects.requireNonNull(stopNow, "stopNow");
    Objects.requireNonNull(bestPrice, "bestPrice");
    Objects.requireNonNull(updatedAt, "updatedAt");
  }

  /**
   * A trade that is not a runner, as every trade starts.
   *
   * @param tradeId the trade
   * @param timeframe candle size of the signal
   * @param target1 first target
   * @param target2 second target, or {@code null}
   * @param atr average true range of the signal candle
   * @param plan which exit rules apply
   * @param stage where the trade stands
   * @param stopNow stop-loss now
   * @param openContracts contracts still open
   * @param bestPrice most favourable price seen since entry
   * @param partialContracts contracts taken off so far
   * @param target1HitAt when target 1 was reached, or {@code null}
   * @param target2HitAt when target 2 was reached, or {@code null}
   * @param timeStopAt time limit, or {@code null}
   * @param pendingClientId order whose answer was lost, or {@code null}
   * @param pendingKind what that order was for
   * @param pendingSince when it was sent
   * @param exitReason why the manager is closing the trade, or {@code null}
   * @param exitAttempts closing orders sent so far
   * @param updatedAt last change
   */
  public TradeManagement(
      long tradeId,
      Timeframe timeframe,
      BigDecimal target1,
      BigDecimal target2,
      BigDecimal atr,
      ExitPlan plan,
      ManagementStage stage,
      BigDecimal stopNow,
      long openContracts,
      BigDecimal bestPrice,
      long partialContracts,
      Instant target1HitAt,
      Instant target2HitAt,
      Instant timeStopAt,
      String pendingClientId,
      PendingKind pendingKind,
      Instant pendingSince,
      ExitReason exitReason,
      int exitAttempts,
      Instant updatedAt) {
    this(
        tradeId,
        timeframe,
        target1,
        target2,
        atr,
        plan,
        stage,
        stopNow,
        openContracts,
        bestPrice,
        partialContracts,
        target1HitAt,
        target2HitAt,
        timeStopAt,
        pendingClientId,
        pendingKind,
        pendingSince,
        exitReason,
        exitAttempts,
        updatedAt,
        null,
        null);
  }

  /** Returns {@code true} when the last part of a scalp runs on as a swing (ADR-0121). */
  public boolean runner() {
    return runnerSince != null;
  }

  /**
   * Returns a copy that runs on as a swing (ADR-0121): managed on a bigger chart, with a further
   * final target. The stop stays where it is.
   *
   * @param frame the swing's chart
   * @param frameAtr that chart's average true range
   * @param target the new final target
   * @param now when
   * @return the copy, in stage {@code SECURED}
   */
  public TradeManagement asRunner(
      Timeframe frame, BigDecimal frameAtr, BigDecimal target, Instant now) {
    return new TradeManagement(
        tradeId,
        frame,
        target1,
        target2,
        frameAtr,
        plan,
        ManagementStage.SECURED,
        stopNow,
        openContracts,
        bestPrice,
        partialContracts,
        target1HitAt,
        target2HitAt,
        timeStopAt,
        pendingClientId,
        pendingKind,
        pendingSince,
        exitReason,
        exitAttempts,
        now,
        now,
        target);
  }

  /** Returns {@code true} while a manager order's answer is still unknown. */
  public boolean hasPending() {
    return pendingClientId != null;
  }

  /** Returns {@code true} once the price has reached target 1. */
  public boolean target1Reached() {
    return target1HitAt != null;
  }

  /** Returns {@code true} once the price has reached target 2. */
  public boolean target2Reached() {
    return target2HitAt != null;
  }

  /** Returns {@code true} when this trade banks a second part at target 2 (ADR-0041). */
  public boolean hasTarget2() {
    return target2 != null;
  }

  /**
   * Returns a copy marking target 2 as reached.
   *
   * @param at when the price reached it
   * @return the copy
   */
  public TradeManagement withTarget2Hit(Instant at) {
    return new TradeManagement(
        tradeId,
        timeframe,
        target1,
        target2,
        atr,
        plan,
        stage,
        stopNow,
        openContracts,
        bestPrice,
        partialContracts,
        target1HitAt,
        at,
        timeStopAt,
        pendingClientId,
        pendingKind,
        pendingSince,
        exitReason,
        exitAttempts,
        at,
        runnerSince,
        runnerTarget);
  }

  /**
   * Returns a copy in another stage.
   *
   * @param newStage the stage
   * @param now when
   * @return the copy
   */
  public TradeManagement withStage(ManagementStage newStage, Instant now) {
    return new TradeManagement(
        tradeId,
        timeframe,
        target1,
        target2,
        atr,
        plan,
        newStage,
        stopNow,
        openContracts,
        bestPrice,
        partialContracts,
        target1HitAt,
        target2HitAt,
        timeStopAt,
        pendingClientId,
        pendingKind,
        pendingSince,
        exitReason,
        exitAttempts,
        now,
        runnerSince,
        runnerTarget);
  }

  /**
   * Returns a copy with a new stop on the exchange.
   *
   * @param stop the stop now
   * @param newStage the stage the move puts the trade in
   * @param now when
   * @return the copy
   */
  public TradeManagement withStop(BigDecimal stop, ManagementStage newStage, Instant now) {
    return new TradeManagement(
        tradeId,
        timeframe,
        target1,
        target2,
        atr,
        plan,
        newStage,
        stop,
        openContracts,
        bestPrice,
        partialContracts,
        target1HitAt,
        target2HitAt,
        timeStopAt,
        pendingClientId,
        pendingKind,
        pendingSince,
        exitReason,
        exitAttempts,
        now,
        runnerSince,
        runnerTarget);
  }

  /**
   * Returns a copy with a new best price.
   *
   * @param best most favourable price seen
   * @param now when
   * @return the copy
   */
  public TradeManagement withBest(BigDecimal best, Instant now) {
    return new TradeManagement(
        tradeId,
        timeframe,
        target1,
        target2,
        atr,
        plan,
        stage,
        stopNow,
        openContracts,
        best,
        partialContracts,
        target1HitAt,
        target2HitAt,
        timeStopAt,
        pendingClientId,
        pendingKind,
        pendingSince,
        exitReason,
        exitAttempts,
        now,
        runnerSince,
        runnerTarget);
  }

  /**
   * Returns a copy marking target 1 as reached.
   *
   * @param at when the price reached it
   * @return the copy
   */
  public TradeManagement withTarget1Hit(Instant at) {
    return new TradeManagement(
        tradeId,
        timeframe,
        target1,
        target2,
        atr,
        plan,
        stage,
        stopNow,
        openContracts,
        bestPrice,
        partialContracts,
        at,
        target2HitAt,
        timeStopAt,
        pendingClientId,
        pendingKind,
        pendingSince,
        exitReason,
        exitAttempts,
        at,
        runnerSince,
        runnerTarget);
  }

  /**
   * Returns a copy after part of the position was taken off.
   *
   * @param taken contracts closed
   * @param now when
   * @return the copy, with no order pending
   */
  public TradeManagement withPartial(long taken, Instant now) {
    return new TradeManagement(
        tradeId,
        timeframe,
        target1,
        target2,
        atr,
        plan,
        stage,
        stopNow,
        Math.max(0, openContracts - taken),
        bestPrice,
        partialContracts + taken,
        target1HitAt,
        target2HitAt,
        timeStopAt,
        null,
        null,
        null,
        exitReason,
        exitAttempts,
        now,
        runnerSince,
        runnerTarget);
  }

  /**
   * Returns a copy with an order whose answer is awaited.
   *
   * @param clientId its client order id
   * @param kind what it is for
   * @param now when it was sent
   * @return the copy
   */
  public TradeManagement withPending(String clientId, PendingKind kind, Instant now) {
    return new TradeManagement(
        tradeId,
        timeframe,
        target1,
        target2,
        atr,
        plan,
        stage,
        stopNow,
        openContracts,
        bestPrice,
        partialContracts,
        target1HitAt,
        target2HitAt,
        timeStopAt,
        clientId,
        kind,
        now,
        exitReason,
        exitAttempts,
        now,
        runnerSince,
        runnerTarget);
  }

  /**
   * Returns a copy with no order awaited.
   *
   * @param now when
   * @return the copy
   */
  public TradeManagement withoutPending(Instant now) {
    return new TradeManagement(
        tradeId,
        timeframe,
        target1,
        target2,
        atr,
        plan,
        stage,
        stopNow,
        openContracts,
        bestPrice,
        partialContracts,
        target1HitAt,
        target2HitAt,
        timeStopAt,
        null,
        null,
        null,
        exitReason,
        exitAttempts,
        now,
        runnerSince,
        runnerTarget);
  }

  /**
   * Returns a copy that is closing the trade: stage {@code EXITING}, one more attempt counted.
   *
   * @param reason why it closes
   * @param now when
   * @return the copy
   */
  public TradeManagement exiting(ExitReason reason, Instant now) {
    return new TradeManagement(
        tradeId,
        timeframe,
        target1,
        target2,
        atr,
        plan,
        ManagementStage.EXITING,
        stopNow,
        openContracts,
        bestPrice,
        partialContracts,
        target1HitAt,
        target2HitAt,
        timeStopAt,
        pendingClientId,
        pendingKind,
        pendingSince,
        reason,
        exitAttempts + 1,
        now,
        runnerSince,
        runnerTarget);
  }

  /**
   * Returns a copy that gave up closing: back to the stage the trade had reached, no exit reason.
   *
   * @param now when
   * @return the copy
   */
  public TradeManagement exitAbandoned(Instant now) {
    ManagementStage back =
        target2Reached()
            ? ManagementStage.SECURED
            : target1Reached() ? ManagementStage.BREAK_EVEN : ManagementStage.INITIAL;
    return new TradeManagement(
        tradeId,
        timeframe,
        target1,
        target2,
        atr,
        plan,
        back,
        stopNow,
        openContracts,
        bestPrice,
        partialContracts,
        target1HitAt,
        target2HitAt,
        timeStopAt,
        null,
        null,
        null,
        null,
        exitAttempts,
        now,
        runnerSince,
        runnerTarget);
  }

  /**
   * Returns a copy with the closing attempts counted from zero again (a close by hand).
   *
   * @param now when
   * @return the copy
   */
  public TradeManagement withAttemptsReset(Instant now) {
    return new TradeManagement(
        tradeId,
        timeframe,
        target1,
        target2,
        atr,
        plan,
        stage,
        stopNow,
        openContracts,
        bestPrice,
        partialContracts,
        target1HitAt,
        target2HitAt,
        timeStopAt,
        pendingClientId,
        pendingKind,
        pendingSince,
        exitReason,
        0,
        now,
        runnerSince,
        runnerTarget);
  }
}
