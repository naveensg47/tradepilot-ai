package ai.tradepilot.api.autopilot;

import ai.tradepilot.api.market.Decimals;
import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.execution.manager.TradeManagement;
import ai.tradepilot.execution.trade.ManagedTrade;
import ai.tradepilot.risk.quality.SetupGrade;
import ai.tradepilot.signal.basis.StrategyBasis;
import ai.tradepilot.signal.style.SignalTypes;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * One real trade on the Autopilot and Positions pages. Money and prices are plain strings so no
 * precision is lost in the browser.
 *
 * @param id trade id
 * @param decisionId the decision it trades (links to AI Insights)
 * @param symbol instrument
 * @param direction LONG or SHORT
 * @param status where it stands (see {@code TradeStatus})
 * @param contracts contracts ordered
 * @param filledContracts contracts filled
 * @param plannedEntry entry limit price
 * @param stopPrice stop-loss price on the exchange
 * @param takeProfitPrice take-profit price on the exchange
 * @param entryPrice average entry fill, null until filled
 * @param exitPrice average exit fill, null until closed
 * @param fees fees paid, null until closed
 * @param pnl result after fees, null until closed
 * @param riskPct risk allowed, percent of balance
 * @param riskAmount money lost at the stop, before fees
 * @param exitReason what closed it, null until closed
 * @param note plain-language note, such as why it was rejected
 * @param createdAt when it was sent
 * @param entryExpiresAt when an unfilled entry is cancelled
 * @param openedAt when the entry fill was seen
 * @param closedAt when the close was seen
 * @param plan where the trade manager has it, null before the entry fills
 * @param setupGrade A_PLUS (full per-trade risk) or STANDARD (the configured share of it,
 *     ADR-0064); the size actually used is {@code riskPct}, never implied by the grade. Null when
 *     not graded (grading off, IR-08) and for trades made before setup grades
 * @param venue Delta account the order went to: TESTNET (demo money) or LIVE (real money, ADR-0109)
 * @param tradeType SCALP, INTRADAY or SWING (ADR-0114); null when it cannot be told
 * @param tradeTypeInferred true when the type was worked out from the candle size of a trade made
 *     before the AI picked types
 * @param tradeTypeChart the chart the type is read on, for example {@code 1h}
 * @param target1 TP1 as planned, moved like the entry (testnet price alignment); null when unknown
 * @param target2 TP2 as planned, or null
 * @param target3 TP3 (the final target) as planned, or null
 * @param strategy the strategy the trade is based on and why (ADR-0129); null when unknown
 */
public record TradeView(
    long id,
    long decisionId,
    String symbol,
    String direction,
    String status,
    long contracts,
    long filledContracts,
    String plannedEntry,
    String stopPrice,
    String takeProfitPrice,
    String entryPrice,
    String exitPrice,
    String fees,
    String pnl,
    String riskPct,
    String riskAmount,
    String exitReason,
    String note,
    Instant createdAt,
    Instant entryExpiresAt,
    Instant openedAt,
    Instant closedAt,
    PlanView plan,
    String setupGrade,
    String venue,
    String tradeType,
    boolean tradeTypeInferred,
    String tradeTypeChart,
    String target1,
    String target2,
    String target3,
    StrategyBasis strategy) {

  /**
   * Converts a stored trade the manager has no state for.
   *
   * @param t the trade
   * @return the view without a plan
   */
  static TradeView from(ManagedTrade t) {
    return from(t, null, null, ExchangeVenue.TESTNET, null, null);
  }

  /**
   * Converts a stored trade with the trade manager's state.
   *
   * @param t the trade
   * @param m the manager's state, {@code null} when it has none
   * @param grade the setup grade the trade was sized by, {@code null} when unknown
   * @param venue the Delta account it went to
   * @param type the trade type and planned targets of its signal, {@code null} when unknown
   * @param strategy what the trade is based on, {@code null} when unknown
   * @return the view
   */
  static TradeView from(
      ManagedTrade t,
      TradeManagement m,
      SetupGrade grade,
      ExchangeVenue venue,
      SignalTypes.SignalType type,
      StrategyBasis strategy) {
    // Targets move with the entry when the plan was shifted to the testnet price (ADR-0034).
    BigDecimal shift =
        type == null || type.entry() == null || t.plannedEntry() == null
            ? BigDecimal.ZERO
            : t.plannedEntry().subtract(type.entry());
    return new TradeView(
        t.id(),
        t.decisionId(),
        t.symbol(),
        t.direction().name(),
        t.status().name(),
        t.contracts(),
        t.filledContracts(),
        Decimals.text(t.plannedEntry()),
        Decimals.text(t.stopPrice()),
        Decimals.text(t.takeProfitPrice()),
        Decimals.text(t.entryPrice()),
        Decimals.text(t.exitPrice()),
        Decimals.text(t.fees()),
        Decimals.text(t.pnl()),
        Decimals.text(t.riskPct()),
        Decimals.text(t.riskAmount()),
        t.exitReason() == null ? null : t.exitReason().name(),
        t.note(),
        t.createdAt(),
        t.entryExpiresAt(),
        t.openedAt(),
        t.closedAt(),
        m == null ? null : PlanView.from(m),
        grade == null ? null : grade.name(),
        (venue == null ? ExchangeVenue.TESTNET : venue).name(),
        type == null || type.style() == null ? null : type.style().name(),
        type != null && type.inferred(),
        type == null ? null : type.timeframe().code(),
        type == null ? null : shifted(type.target1(), shift),
        type == null ? null : shifted(type.target2(), shift),
        type == null ? null : shifted(type.target3(), shift),
        strategy);
  }

  /** A planned price moved by the entry's shift, as text; {@code null} stays {@code null}. */
  private static String shifted(BigDecimal price, BigDecimal shift) {
    return price == null || price.signum() == 0 ? null : Decimals.text(price.add(shift));
  }

  /**
   * Where the trade manager has the trade (ADR-0026). Data only; the page words it.
   *
   * @param exitPlan STANDARD, or FIXED / FIXED_BREAK_EVEN for an adopted strategy's trade, whose
   *     stop and target stay as placed and which closes at {@code timeStopAt} (ADR-0031); for
   *     FIXED_BREAK_EVEN {@code target1} is where the stop moves to the entry
   * @param stage INITIAL, BREAK_EVEN, TRAILING, SECURED (target 2 reached, stop locked in profit,
   *     ADR-0041) or EXITING
   * @param stopNow stop-loss on the exchange now
   * @param target1 first target, where part is taken off and the stop goes to break-even
   * @param openContracts contracts still open
   * @param target2 second target, where a second part is taken off and the stop is locked at target
   *     1; null when the trade has none
   * @param partialContracts contracts taken off at targets 1 and 2
   * @param target1HitAt when target 1 was reached, null before
   * @param target2HitAt when target 2 was reached, null before
   * @param timeStopAt closed at market then if target 1 has not been reached; null when time stops
   *     are off (ADR-0116)
   * @param exitReason why the manager is closing it, null when it is not
   * @param runnerSince when the last part of a scalp became a swing (ADR-0121), null when it did
   *     not
   * @param runnerTarget that swing's final target, null when it is not one
   */
  public record PlanView(
      String exitPlan,
      String stage,
      String stopNow,
      String target1,
      long openContracts,
      String target2,
      long partialContracts,
      Instant target1HitAt,
      Instant target2HitAt,
      Instant timeStopAt,
      String exitReason,
      Instant runnerSince,
      String runnerTarget) {

    /** Builds the view from the manager's state. */
    static PlanView from(TradeManagement m) {
      return new PlanView(
          m.plan().name(),
          m.stage().name(),
          Decimals.text(m.stopNow()),
          Decimals.text(m.target1()),
          m.openContracts(),
          m.target2() == null ? null : Decimals.text(m.target2()),
          m.partialContracts(),
          m.target1HitAt(),
          m.target2HitAt(),
          m.timeStopAt(),
          m.exitReason() == null ? null : m.exitReason().name(),
          m.runnerSince(),
          m.runnerTarget() == null ? null : Decimals.text(m.runnerTarget()));
    }
  }
}
