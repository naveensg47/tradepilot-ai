package ai.tradepilot.api.insights;

import ai.tradepilot.analysis.judge.ReadyTrade;
import ai.tradepilot.signal.ailed.AiLedSettings;
import ai.tradepilot.signal.ailed.ArmedTrade;
import ai.tradepilot.signal.ailed.ShadowEntryWindow;
import ai.tradepilot.signal.basis.StrategyBasis;
import ai.tradepilot.signal.style.StyleProfile;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * A ready trade as the screen shows it (ADR-0039): enter when the price reaches the trigger.
 *
 * @param id ready trade id
 * @param symbol instrument
 * @param direction LONG or SHORT
 * @param setupType kind of setup
 * @param conviction 1 to 5
 * @param triggerPrice price that enters the trade
 * @param stopPrice stop-loss
 * @param target1 TP1
 * @param target2 TP2, "0" when none
 * @param target3 TP3, "0" when none
 * @param reason the AI's reason
 * @param createdAt when armed
 * @param expiresAt when the idea runs out
 * @param sourceDecisionId the AI read that made it
 * @param context plain-language plan context
 * @param shadowWindow when the entry may come, estimated
 * @param tradeType SCALP, INTRADAY or SWING as the AI planned it (ADR-0114); null on older ideas
 * @param strategy the strategy the plan is based on and why (ADR-0129)
 */
public record ReadyTradeView(
    long id,
    String symbol,
    String direction,
    String setupType,
    int conviction,
    String triggerPrice,
    String stopPrice,
    String target1,
    String target2,
    String target3,
    String reason,
    Instant createdAt,
    Instant expiresAt,
    long sourceDecisionId,
    PlanContext context,
    ShadowEntryWindow shadowWindow,
    String tradeType,
    StrategyBasis strategy) {

  /**
   * Builds the view.
   *
   * @param t the armed trade
   * @return the view
   */
  public static ReadyTradeView from(ArmedTrade t, AiLedSettings settings, StyleProfile profile) {
    ReadyTrade r = t.idea();
    return new ReadyTradeView(
        t.id(),
        t.symbol(),
        r.direction().name(),
        r.setupType().name(),
        r.conviction(),
        price(r.trigger()),
        price(r.stop()),
        price(r.target1()),
        price(r.target2()),
        price(r.target3()),
        r.reason(),
        t.createdAt(),
        t.expiresAt(),
        t.sourceDecisionId(),
        contextFor(t, settings),
        ShadowEntryWindow.estimate(t, settings, profile),
        r.style() == null ? null : r.style().name(),
        StrategyBasis.of(r.setupType(), StrategyBasis.Origin.AI_PLAN, r.reason()));
  }

  /** Price points at the planned trigger. Estimates never authorize a trade. */
  public record PlanContext(
      String triggerSense,
      String priceAtArming,
      String chaseBoundary,
      String costPoints,
      String targetFloor,
      String netTargetPoints,
      String netRiskReward) {}

  static PlanContext contextFor(ArmedTrade t, AiLedSettings settings) {
    ReadyTrade r = t.idea();
    BigDecimal cost = settings.costOf(t.symbol());
    BigDecimal floor = settings.firstTargetFloorOf(t.symbol());
    BigDecimal sign = BigDecimal.valueOf(r.direction().sign());
    BigDecimal trigger = BigDecimal.valueOf(r.trigger());
    BigDecimal move = BigDecimal.valueOf(r.target1()).subtract(trigger);
    BigDecimal reward = move.multiply(sign);
    BigDecimal risk = trigger.subtract(BigDecimal.valueOf(r.stop())).multiply(sign);
    boolean valid = reward.signum() > 0 && risk.signum() > 0;
    if (cost != null && cost.signum() < 0) cost = null;
    BigDecimal net = valid && cost != null ? reward.subtract(cost) : null;
    return new PlanContext(
        r.trigger() >= t.priceAtArming() ? "AT_OR_ABOVE" : "AT_OR_BELOW",
        price(t.priceAtArming()),
        valid
            ? trigger
                .add(move.multiply(BigDecimal.valueOf(ArmedTrade.CHASE_SHARE)))
                .setScale(8, java.math.RoundingMode.HALF_UP)
                .stripTrailingZeros()
                .toPlainString()
            : null,
        cost == null ? null : cost.toPlainString(),
        floor == null || floor.signum() <= 0 ? null : floor.toPlainString(),
        net == null ? null : net.stripTrailingZeros().toPlainString(),
        net == null
            ? null
            : net.divide(risk.add(cost), 2, java.math.RoundingMode.HALF_UP).toPlainString());
  }

  /** A price as plain text. */
  private static String price(double value) {
    return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
  }
}
