package ai.tradepilot.journal.performance;

import ai.tradepilot.journal.performance.GoLiveReadiness.Check;
import ai.tradepilot.journal.performance.GoLiveReadiness.Result;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

/**
 * The go-live readiness check (HLD "Go-live gate"): code, not a feeling, decides when the autopilot
 * has proven itself on the testnet. A pure function of the all-time report, so the thresholds are
 * easy to test.
 *
 * <p>Backtest agreement is shown as "not measured": since ADR-0039 the AI writes its own plan for
 * every trade instead of following one fixed strategy, so there is no single backtest to compare
 * with. Every other check must pass.
 */
public final class GoLiveGate {

  private GoLiveGate() {}

  /**
   * Runs every check.
   *
   * @param allTime the all-time report
   * @param recent the report for the clean-operations window (only its discipline record is used)
   * @param tradingSince when the first trade was opened, or null
   * @param settings thresholds
   * @param now current time
   * @return the readiness, check by check
   */
  public static GoLiveReadiness evaluate(
      PerformanceReport allTime,
      PerformanceReport recent,
      Instant tradingSince,
      GoLiveProperties settings,
      Instant now) {
    long daysNeeded = settings.minTestnetTime().toDays();
    long days = tradingSince == null ? 0 : Duration.between(tradingSince, now).toDays();
    long cleanDays = settings.cleanOperationsFor().toDays();
    Double drawdown = allTime.maxDrawdownPct();
    List<Check> checks =
        List.of(
            new Check(
                "TIME",
                "Traded long enough",
                pass(days >= daysNeeded),
                "%d of %d days on the testnet".formatted(Math.min(days, daysNeeded), daysNeeded)),
            new Check(
                "SAMPLE",
                "Enough trades",
                pass(allTime.trades() >= settings.minTrades()),
                "%d of %d closed trades"
                    .formatted(
                        Math.min(allTime.trades(), settings.minTrades()), settings.minTrades())),
            new Check(
                "EXPECTANCY",
                "Makes money after fees",
                pass(allTime.trades() > 0 && allTime.expectancy().signum() > 0),
                allTime.trades() == 0
                    ? "No closed trades yet"
                    : "Average result per trade %s after fees"
                        .formatted(money(allTime.expectancy()))),
            new Check(
                "DRAWDOWN",
                "Losses stayed small",
                drawdown == null
                    ? Result.NOT_YET
                    : pass(allTime.trades() > 0 && drawdown <= settings.maxDrawdownPct()),
                drawdown == null
                    ? "No balance recorded yet"
                    : "Deepest fall %.1f%% (limit %.0f%%)"
                        .formatted(drawdown, settings.maxDrawdownPct())),
            new Check(
                "DISCIPLINE",
                "Never went past a safety rule",
                pass(allTime.discipline().tradesPastARule() == 0),
                allTime.discipline().tradesPastARule() == 0
                    ? "No trade skipped its safety check; %d ideas were blocked by the rules"
                        .formatted(allTime.discipline().blockedByRules())
                    : "%d trades went past a safety check"
                        .formatted(allTime.discipline().tradesPastARule())),
            new Check(
                "OPERATIONS",
                "App and exchange agree",
                pass(recent.discipline().mismatches() == 0),
                recent.discipline().mismatches() == 0
                    ? "No mismatch with Delta in the last %d days".formatted(cleanDays)
                    : "%d mismatches with Delta in the last %d days"
                        .formatted(recent.discipline().mismatches(), cleanDays)),
            new Check(
                "BACKTEST",
                "Matches the backtest",
                Result.NOT_MEASURED,
                "The AI writes its own plan for every trade, so there is no single backtest to"
                    + " compare with. Not counted."));
    boolean ready =
        checks.stream()
            .allMatch(c -> c.result() == Result.PASS || c.result() == Result.NOT_MEASURED);
    return new GoLiveReadiness(ready, tradingSince, checks);
  }

  private static Result pass(boolean ok) {
    return ok ? Result.PASS : Result.NOT_YET;
  }

  /** Signed money with 2 decimals, like {@code +$1.25}. */
  private static String money(java.math.BigDecimal value) {
    String abs =
        String.format(Locale.ROOT, "$%,.2f", value.abs().setScale(2, RoundingMode.HALF_EVEN));
    return (value.signum() < 0 ? "-" : "+") + abs;
  }
}
