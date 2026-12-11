package ai.tradepilot.signal.ailed;

import ai.tradepilot.analysis.judge.claude.AiBudgetStatus;
import ai.tradepilot.analysis.judge.claude.DailyAiBudget;
import ai.tradepilot.signal.style.StyleProfile;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Decides when the AI reads an instrument itself and writes the trader's limits for its plan
 * (ADR-0037). Code no longer has to find a setup first: at a steady pace the AI looks at the
 * levels, candles and news and may plan a trade, which code then checks.
 *
 * <p>The pace is aligned to the clock ({@link AiLedSettings#every()}), so a 5 minute style still
 * asks every 15 minutes by default, and stops at {@link AiLedSettings#budgetShare()} of the day's
 * AI budget, leaving the rest for code candidates.
 */
@Component
public class AiLedRead {

  private static final Logger log = LoggerFactory.getLogger(AiLedRead.class);

  private final AiLedSettings settings;
  private final Supplier<AiBudgetStatus> budget;
  private final Function<String, String> recentCalls;

  /**
   * The constructor Spring uses.
   *
   * @param settings pace, instruments and limits
   * @param budget the daily AI budget
   * @param recentCalls the AI's own track record (daily learning)
   */
  @Autowired
  public AiLedRead(AiLedSettings settings, DailyAiBudget budget, RecentCalls recentCalls) {
    this(settings, budget::status, recentCalls::of);
  }

  /**
   * With any budget source and no track record, for tests.
   *
   * @param settings pace, instruments and limits
   * @param budget current spend and limit
   */
  public AiLedRead(AiLedSettings settings, Supplier<AiBudgetStatus> budget) {
    this(settings, budget, symbol -> "");
  }

  /**
   * With any budget source and track record, for tests.
   *
   * @param settings pace, instruments and limits
   * @param budget current spend and limit
   * @param recentCalls the track record of an instrument as plain lines ("" for none)
   */
  public AiLedRead(
      AiLedSettings settings,
      Supplier<AiBudgetStatus> budget,
      Function<String, String> recentCalls) {
    this.settings = settings;
    this.budget = budget;
    this.recentCalls = recentCalls;
  }

  /**
   * The settings.
   *
   * @return pace, instruments and limits
   */
  public AiLedSettings settings() {
    return settings;
  }

  /**
   * Why the AI does not read this candle itself, or empty when it should.
   *
   * @param symbol instrument symbol
   * @param closeTime close time of the candle that just closed
   * @return the reason not to ask, or empty to ask
   */
  public Optional<String> notNow(String symbol, Instant closeTime) {
    if (!settings.covers(symbol)) {
      return Optional.of("the AI's own read is off for " + symbol);
    }
    long step = settings.every().toSeconds();
    if (closeTime.getEpochSecond() % step != 0) {
      return Optional.of("the AI reads the market itself every %d minutes".formatted(step / 60));
    }
    AiBudgetStatus status = budget.get();
    if (status != null && status.limitDollars() != null && status.limitDollars().signum() > 0) {
      BigDecimal allowed = status.limitDollars().multiply(settings.budgetShare());
      if (status.spentDollars() != null && status.spentDollars().compareTo(allowed) >= 0) {
        log.info(
            "AI's own read paused for {}: ${} of ${} spent today (share {})",
            symbol,
            status.spentDollars().toPlainString(),
            status.limitDollars().toPlainString(),
            settings.budgetShare().toPlainString());
        return Optional.of(
            "the AI's own reads used their share of today's AI budget; code setups are still"
                + " judged");
      }
    }
    return Optional.empty();
  }

  /**
   * The trader's limits for the AI's own plan, as plain lines for the prompt: the stop range from
   * the style (in points, from the candle range now), the smallest first target and the costs; then
   * the AI's own recent calls on the instrument and how they went, so it learns from them daily.
   *
   * @param symbol instrument symbol
   * @param atr average candle range at the close
   * @param profile the instrument's trading style
   * @return the brief
   */
  public String brief(String symbol, double atr, StyleProfile profile) {
    double closest = profile.minStopAtr().doubleValue() * atr;
    double widest = profile.maxStopAtr().doubleValue() * atr;
    BigDecimal first = minFirstTarget(symbol, profile);
    BigDecimal cost = settings.costOf(symbol);
    StringBuilder text = new StringBuilder(256);
    text.append(
        f(
            "- stop between %s and %s points from the entry (the market's normal candle range now"
                + " is about %s points)%n",
            points(closest), points(widest), points(atr)));
    if (first != null) {
      text.append(f("- TP1 at least %s points from the entry%n", first.toPlainString()));
    }
    text.append(
        f(
            "- the final target must pay at least %sx the risk%n",
            profile.minRewardToRisk().stripTrailingZeros().toPlainString()));
    if (cost != null) {
      text.append(
          f(
              "- trading costs are about %s points per round trip; targets smaller than that are"
                  + " not worth it%n",
              cost.toPlainString()));
    }
    text.append("- the entry is the close of this candle, at market\n");
    String record = recentCalls.apply(symbol);
    if (record != null && !record.isBlank()) {
      text.append(
          "Your own recent calls on this instrument (learn from them: lean on what worked, be"
              + " pickier where you lost, but do not stop trading after a few losses):\n");
      text.append(record.strip()).append('\n');
    }
    return text.toString();
  }

  /**
   * Smallest first target for an instrument: the configured one, else the style's point target.
   *
   * @param symbol instrument symbol
   * @param profile the instrument's trading style
   * @return points, or {@code null} when neither is set
   */
  public BigDecimal minFirstTarget(String symbol, StyleProfile profile) {
    BigDecimal configured = settings.minFirstTargetOf(symbol);
    return configured != null ? configured : profile.targetPointsOf(symbol);
  }

  /** A distance as plain text with at most two decimals. */
  private static String points(double value) {
    return BigDecimal.valueOf(value)
        .setScale(2, RoundingMode.HALF_UP)
        .stripTrailingZeros()
        .toPlainString();
  }

  /** Formats with a fixed locale so decimals always use a dot. */
  private static String f(String pattern, Object... args) {
    return String.format(Locale.ROOT, pattern, args);
  }
}
