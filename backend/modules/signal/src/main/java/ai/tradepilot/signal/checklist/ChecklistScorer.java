package ai.tradepilot.signal.checklist;

import ai.tradepilot.analysis.indicator.IndicatorSnapshot;
import ai.tradepilot.analysis.regime.MarketRegime;
import ai.tradepilot.common.domain.DerivativesStats;
import ai.tradepilot.common.domain.Direction;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Component;

/**
 * Scores a signal 0-100 against the nine-item pre-trade checklist (ADR-0020). Code scores; the AI's
 * conviction is only one item, so the score is repeatable and backtestable.
 *
 * <pre>
 *   score = floor( weight passed ÷ weight applicable × 100 )
 * </pre>
 *
 * A partial item counts half its weight; an n/a item drops out of both sums. The arithmetic runs in
 * half-points so no rounding happens before the final floor.
 *
 * <p>Pure logic (Strategy pattern for each item would be overkill for nine one-line rules): no I/O,
 * no clock, so the same inputs always give the same score.
 */
@Component
public class ChecklistScorer {

  /** Reward-to-risk that passes in full. */
  static final BigDecimal FULL_RR = new BigDecimal("2.0");

  /** Reward-to-risk that counts half. */
  static final BigDecimal HALF_RR = new BigDecimal("1.5");

  /** Conviction that passes the AI item. */
  static final int MIN_CONVICTION = 4;

  /** Funding below this, in percent per 8 hours, is not crowded. */
  static final BigDecimal CROWDED_FUNDING_PCT = new BigDecimal("0.03");

  /**
   * Scores one signal.
   *
   * @param in everything the checklist reads
   * @return the score and its items, in {@link ChecklistItem} order
   */
  public Checklist score(ChecklistInputs in) {
    List<ChecklistEntry> items = new ArrayList<>(ChecklistItem.values().length);
    items.add(trend(in.direction(), in.regime()));
    items.add(rewardToRisk(in.rewardToRisk()));
    items.add(conviction(in.conviction()));
    items.add(volume(in.indicators()));
    items.add(momentumRoom(in.direction(), in.indicators()));
    items.add(funding(in.direction(), in.derivatives()));
    items.add(openInterest(in));
    items.add(eventClear(in.nextHighImpactEvent()));
    items.add(new ChecklistEntry(ChecklistItem.NEWS, CheckStatus.NA, "News arrives in Phase 3"));
    return new Checklist(scoreOf(items), items);
  }

  /** Weight passed over weight applicable, in half-points, floored to a whole percentage. */
  static int scoreOf(List<ChecklistEntry> items) {
    int applicableHalves = 0;
    int passedHalves = 0;
    for (ChecklistEntry e : items) {
      int halves = e.item().weight() * 2;
      switch (e.status()) {
        case PASS -> {
          applicableHalves += halves;
          passedHalves += halves;
        }
        case PARTIAL -> {
          applicableHalves += halves;
          passedHalves += halves / 2;
        }
        case FAIL -> applicableHalves += halves;
        case NA -> {
          // left out of both sums
        }
      }
    }
    return applicableHalves == 0 ? 0 : passedHalves * 100 / applicableHalves;
  }

  /** Trend: the direction agrees with the regime, or the market is ranging. */
  private static ChecklistEntry trend(Direction direction, MarketRegime regime) {
    if (regime == null) {
      return entry(ChecklistItem.TREND, CheckStatus.NA, "Market type unknown");
    }
    boolean agrees =
        regime == MarketRegime.RANGING
            || (regime == MarketRegime.TRENDING_UP && direction == Direction.LONG)
            || (regime == MarketRegime.TRENDING_DOWN && direction == Direction.SHORT);
    return entry(
        ChecklistItem.TREND,
        agrees ? CheckStatus.PASS : CheckStatus.FAIL,
        agrees ? "Goes with the market" : "Goes against the market");
  }

  /** Reward-to-risk: 2.0 or more passes, 1.5 to 2.0 counts half. */
  private static ChecklistEntry rewardToRisk(BigDecimal rr) {
    CheckStatus status =
        rr.compareTo(FULL_RR) >= 0
            ? CheckStatus.PASS
            : rr.compareTo(HALF_RR) >= 0 ? CheckStatus.PARTIAL : CheckStatus.FAIL;
    return entry(
        ChecklistItem.REWARD_TO_RISK,
        status,
        "Can win %s× the risk (2 wanted)".formatted(rr.stripTrailingZeros().toPlainString()));
  }

  /** AI conviction: 4 or 5 of 5 passes. */
  private static ChecklistEntry conviction(int conviction) {
    return entry(
        ChecklistItem.AI_CONVICTION,
        conviction >= MIN_CONVICTION ? CheckStatus.PASS : CheckStatus.FAIL,
        "AI is %d/5 sure (4 wanted)".formatted(conviction));
  }

  /** Volume: the signal candle traded at least its 20-candle average. */
  private static ChecklistEntry volume(IndicatorSnapshot ind) {
    double ratio = ind.volumeRatio();
    if (!Double.isFinite(ratio)) {
      return entry(ChecklistItem.VOLUME, CheckStatus.NA, "Volume unknown");
    }
    return entry(
        ChecklistItem.VOLUME,
        ratio >= 1.0 ? CheckStatus.PASS : CheckStatus.FAIL,
        "Volume %s of normal".formatted(percent(ratio)));
  }

  /** Momentum room: a long needs RSI below 70, a short RSI above 30. */
  private static ChecklistEntry momentumRoom(Direction direction, IndicatorSnapshot ind) {
    double rsi = ind.rsi14();
    if (!Double.isFinite(rsi)) {
      return entry(ChecklistItem.MOMENTUM_ROOM, CheckStatus.NA, "RSI unknown");
    }
    boolean room = direction == Direction.LONG ? rsi < 70 : rsi > 30;
    return entry(
        ChecklistItem.MOMENTUM_ROOM,
        room ? CheckStatus.PASS : CheckStatus.FAIL,
        room
            ? "Move not stretched (RSI %.0f)".formatted(rsi)
            : "Move already stretched (RSI %.0f)".formatted(rsi));
  }

  /**
   * Funding: passes when small (under 0.03% per 8 h) or when it pays our side (negative funding
   * pays longs, positive pays shorts).
   */
  private static ChecklistEntry funding(Direction direction, DerivativesStats stats) {
    if (stats == null || stats.fundingRatePct() == null) {
      return entry(ChecklistItem.FUNDING, CheckStatus.NA, "Funding unknown");
    }
    BigDecimal f = stats.fundingRatePct();
    boolean paysUs = direction == Direction.LONG ? f.signum() < 0 : f.signum() > 0;
    boolean small = f.abs().compareTo(CROWDED_FUNDING_PCT) < 0;
    return entry(
        ChecklistItem.FUNDING,
        small || paysUs ? CheckStatus.PASS : CheckStatus.FAIL,
        small || paysUs ? "Not crowded on our side" : "Too many traders already on our side");
  }

  /**
   * Open interest: rising open interest (Delta's 6-hour change) together with price moving our way
   * over the last four candles means new money backs the move. A change of exactly zero means the
   * exchange does not measure it, as on the testnet, so the item is left out (ADR-0169).
   */
  private static ChecklistEntry openInterest(ChecklistInputs in) {
    DerivativesStats stats = in.derivatives();
    if (stats == null
        || stats.openInterestChangeUsd6h() == null
        || stats.openInterestChangeUsd6h().signum() == 0
        || in.closeBefore() == null) {
      return entry(ChecklistItem.OPEN_INTEREST, CheckStatus.NA, "Open interest unknown");
    }
    int priceMove = in.closeNow().compareTo(in.closeBefore());
    boolean priceOurWay = in.direction() == Direction.LONG ? priceMove > 0 : priceMove < 0;
    boolean oiRising = stats.openInterestChangeUsd6h().signum() > 0;
    return entry(
        ChecklistItem.OPEN_INTEREST,
        priceOurWay && oiRising ? CheckStatus.PASS : CheckStatus.FAIL,
        priceOurWay && oiRising ? "New money backs the move" : "No new money behind the move");
  }

  /** Event clear: no high-impact event in the next two hours. */
  private static ChecklistEntry eventClear(String nextEvent) {
    return nextEvent == null
        ? entry(ChecklistItem.EVENT_CLEAR, CheckStatus.PASS, "No big news in the next 2 hours")
        : entry(ChecklistItem.EVENT_CLEAR, CheckStatus.FAIL, "Big news soon: " + nextEvent);
  }

  /** Builds one entry. */
  private static ChecklistEntry entry(ChecklistItem item, CheckStatus status, String detail) {
    return new ChecklistEntry(item, status, detail);
  }

  /** Formats a ratio as a whole percentage, for example 1.34 as "134%". */
  private static String percent(double ratio) {
    return String.format(Locale.ROOT, "%.0f%%", ratio * 100);
  }
}
