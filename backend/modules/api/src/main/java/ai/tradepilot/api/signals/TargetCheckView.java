package ai.tradepilot.api.signals;

import ai.tradepilot.signal.targetcheck.TargetCheckReport;
import ai.tradepilot.signal.targetcheck.TargetCheckRow;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

/**
 * The target check as the UI shows it (ADR-0025). Points are price points before fees.
 *
 * @param symbol instrument symbol
 * @param points the point target checked
 * @param from start of the period
 * @param to end of the period
 * @param trendSetups one row per candle size: trend setups the AI is asked about, replayed
 * @param signals the AI's real signals in the period, replayed
 */
public record TargetCheckView(
    String symbol,
    BigDecimal points,
    Instant from,
    Instant to,
    List<Row> trendSetups,
    Row signals) {

  /**
   * Totals of one group. See {@link TargetCheckRow} for each field.
   *
   * @param timeframe candle size code, {@code null} for real signals
   * @param setups setups replayed
   * @param reachedTarget reached the target before the stop
   * @param stoppedFirst hit the stop first
   * @param timedOut neither within the holding time
   * @param notFilled real signals never filled
   * @param hitRatePct percent that reached the target
   * @param averageResultPoints average points per setup
   * @param medianStopPoints typical stop distance in points
   * @param medianMinutesToTarget typical minutes to the target
   * @param t1HitRatePct percent where the code's first target came before the stop
   * @param medianT1Points typical distance to the code's first target
   */
  public record Row(
      String timeframe,
      int setups,
      int reachedTarget,
      int stoppedFirst,
      int timedOut,
      int notFilled,
      BigDecimal hitRatePct,
      BigDecimal averageResultPoints,
      BigDecimal medianStopPoints,
      Long medianMinutesToTarget,
      BigDecimal t1HitRatePct,
      BigDecimal medianT1Points) {

    /** Maps a domain row. */
    static Row from(TargetCheckRow r) {
      return new Row(
          r.timeframe() == null ? null : r.timeframe().code(),
          r.setups(),
          r.reachedTarget(),
          r.stoppedFirst(),
          r.timedOut(),
          r.notFilled(),
          r.hitRatePct(),
          r.averageResultPoints(),
          r.medianStopPoints(),
          r.medianMinutesToTarget(),
          r.t1HitRatePct(),
          r.medianT1Points());
    }
  }

  /**
   * Maps the domain report.
   *
   * @param report the report
   * @return the view
   */
  static TargetCheckView from(TargetCheckReport report) {
    return new TargetCheckView(
        report.symbol(),
        report.points(),
        report.from(),
        report.to(),
        report.trendSetups().stream().map(Row::from).toList(),
        Row.from(report.signals()));
  }
}
