package ai.tradepilot.signal.ailed;

import ai.tradepilot.signal.style.StyleProfile;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;

/** Fixed-price research envelope only. Never grants execution permission. */
public record ShadowEntryWindow(
    String limit, String firstMinimum, String headroom, String boundary) {
  private static final int SCALE = 8;

  private static String plain(BigDecimal n) {
    return n.stripTrailingZeros().toPlainString();
  }

  private static ShadowEntryWindow unknown(String reason) {
    return new ShadowEntryWindow(reason, null, null, null);
  }

  /** Positive movement in trade direction consumes both remaining reward and stop allowance. */
  public static ShadowEntryWindow estimate(
      ArmedTrade t, AiLedSettings settings, StyleProfile profile) {
    if (profile == null || !Double.isFinite(t.atr()) || t.atr() <= 0) return unknown("NO_CONTEXT");
    var idea = t.idea();
    if (idea.conviction() < profile.minConviction()) return unknown("CONVICTION");
    BigDecimal cost = settings.costOf(t.symbol());
    if (cost == null || cost.signum() < 0) return unknown("UNKNOWN_COST");
    BigDecimal minimum = settings.minFirstTargetOf(t.symbol());
    if (minimum == null) minimum = profile.targetPointsOf(t.symbol());
    BigDecimal floor = settings.firstTargetFloorOf(t.symbol());
    minimum =
        (minimum == null ? BigDecimal.ZERO : minimum).max(floor == null ? BigDecimal.ZERO : floor);
    BigDecimal sign = BigDecimal.valueOf(idea.direction().sign());
    BigDecimal trigger = BigDecimal.valueOf(idea.trigger());
    BigDecimal reward = BigDecimal.valueOf(idea.target1()).subtract(trigger).multiply(sign);
    BigDecimal risk = trigger.subtract(BigDecimal.valueOf(idea.stop())).multiply(sign);
    if (reward.signum() <= 0 || risk.signum() <= 0) return unknown("INVALID_LEVELS");
    BigDecimal last = reward;
    for (double price : new double[] {idea.target2(), idea.target3()})
      if (price > 0) last = last.max(BigDecimal.valueOf(price).subtract(trigger).multiply(sign));
    BigDecimal atr = BigDecimal.valueOf(t.atr());
    BigDecimal rr = profile.minRewardToRisk();
    // last - x >= rr * max(risk + x, minimum stop). Round inward.
    BigDecimal ratio =
        last.subtract(risk.multiply(rr))
            .divide(BigDecimal.ONE.add(rr), SCALE, RoundingMode.FLOOR)
            .min(last.subtract(atr.multiply(profile.minStopAtr()).multiply(rr)));
    BigDecimal width = atr.multiply(profile.maxStopAtr()).subtract(risk);
    BigDecimal first = reward.subtract(minimum);
    BigDecimal positive =
        reward
            .subtract(cost)
            .setScale(SCALE, RoundingMode.CEILING)
            .subtract(BigDecimal.ONE.movePointLeft(SCALE));
    BigDecimal chase =
        reward
            .multiply(BigDecimal.valueOf(ArmedTrade.CHASE_SHARE))
            .setScale(SCALE, RoundingMode.DOWN);
    boolean pullback = (idea.trigger() >= t.priceAtArming()) != (idea.direction().sign() > 0);
    BigDecimal cap = first.min(width).min(ratio).min(positive).min(chase);
    String limit =
        cap.compareTo(first) == 0
            ? "FIRST_TARGET"
            : cap.compareTo(width) == 0
                ? "STOP_WIDTH"
                : cap.compareTo(ratio) == 0
                    ? "FINAL_RATIO"
                    : cap.compareTo(positive) == 0 ? "NET_COST" : "CHASE";
    if (cap.signum() < 0) return new ShadowEntryWindow(limit, plain(minimum), null, null);
    if (pullback && cap.signum() > 0) {
      cap = BigDecimal.ZERO;
      limit = "PULLBACK_TRIGGER";
    }
    return new ShadowEntryWindow(
        limit, plain(minimum), plain(cap), plain(trigger.add(sign.multiply(cap))));
  }

  /** Check a sampled mark against this plan's trigger-side envelope, without inferring a fill. */
  public static boolean contains(
      ArmedTrade t, AiLedSettings settings, StyleProfile profile, BigDecimal mark, Instant at) {
    String boundary = estimate(t, settings, profile).boundary();
    if (boundary == null
        || mark == null
        || mark.signum() <= 0
        || at.isBefore(t.createdAt())
        || !at.isBefore(t.expiresAt())) return false;
    double p = mark.doubleValue();
    return (p - t.idea().stop()) * t.idea().direction().sign() > 0
        && t.triggeredBy(p)
        && !t.stoppedBy(p)
        && !t.chasedBy(p)
        && mark.subtract(new BigDecimal(boundary)).signum() * t.idea().direction().sign() <= 0;
  }
}
