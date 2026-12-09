package ai.tradepilot.api.signals;

import ai.tradepilot.analysis.judge.claude.AiBudgetStatus;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.signal.timeframe.SignalTimeframeChoice;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Each instrument's signal candle size, with what it costs in AI calls.
 *
 * @param choices candle sizes that can be chosen, for example {@code 15m}
 * @param instruments one row per followed instrument
 * @param aiCallsNeeded AI calls a full day needs with these choices, if every close were judged
 *     (closes in a chaotic market are skipped without a call, so real use is lower)
 * @param aiDollarsPerDay the daily AI spending cap in US dollars
 * @param aiSpentToday spent so far today (UTC day)
 * @param aiCostPerCall average cost of one AI call
 * @param aiDailyCostEstimate {@code aiCallsNeeded × aiCostPerCall}: a full day at these choices
 */
public record TimeframesView(
    List<String> choices,
    List<Row> instruments,
    int aiCallsNeeded,
    BigDecimal aiDollarsPerDay,
    BigDecimal aiSpentToday,
    BigDecimal aiCostPerCall,
    BigDecimal aiDailyCostEstimate) {

  /**
   * One instrument.
   *
   * @param symbol instrument symbol
   * @param timeframe candle size code its signals use
   * @param chosen {@code false} while the default applies
   * @param changedAt when it was chosen; {@code null} for the default
   */
  public record Row(String symbol, String timeframe, boolean chosen, Instant changedAt) {}

  /**
   * Builds the view.
   *
   * @param choices the candle sizes that can be chosen
   * @param rows every instrument's current choice
   * @param budget today's AI spending
   * @return the view
   */
  static TimeframesView of(
      List<Timeframe> choices, List<SignalTimeframeChoice> rows, AiBudgetStatus budget) {
    int needed =
        rows.stream()
            .mapToInt(
                r -> (int) (Duration.ofDays(1).toMinutes() / r.timeframe().duration().toMinutes()))
            .sum();
    return new TimeframesView(
        choices.stream().map(Timeframe::code).toList(),
        rows.stream()
            .map(r -> new Row(r.symbol(), r.timeframe().code(), !r.isDefault(), r.changedAt()))
            .toList(),
        needed,
        budget.limitDollars(),
        budget.spentDollars(),
        budget.costPerCall(),
        budget
            .costPerCall()
            .multiply(BigDecimal.valueOf(needed))
            .setScale(2, RoundingMode.HALF_UP));
  }
}
