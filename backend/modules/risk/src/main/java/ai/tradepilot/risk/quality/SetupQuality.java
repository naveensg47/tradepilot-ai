package ai.tradepilot.risk.quality;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * A setup's grade and the share of the per-trade risk it may use (ADR-0064).
 *
 * @param grade A+, standard, or not graded when grading is off
 * @param riskShare share of the per-trade risk, above 0 and at most 1 (1 for A+ and when not
 *     graded)
 * @param why the reason in plain words, for the log and the Autopilot page
 */
public record SetupQuality(SetupGrade grade, BigDecimal riskShare, String why) {

  /**
   * The quality used when grading is switched off: the usual per-trade risk, as before ADR-0064.
   * Its grade is {@link SetupGrade#UNGRADED}, not A+, so nothing shows a grade that was never given
   * (IR-08).
   */
  public static final SetupQuality UNGRADED =
      new SetupQuality(
          SetupGrade.UNGRADED, BigDecimal.ONE, "Sizing by setup quality is off; usual size.");

  /** Requires every field and keeps the share in (0, 1]. */
  public SetupQuality {
    Objects.requireNonNull(grade, "grade");
    Objects.requireNonNull(riskShare, "riskShare");
    Objects.requireNonNull(why, "why");
    if (riskShare.signum() <= 0 || riskShare.compareTo(BigDecimal.ONE) > 0) {
      throw new IllegalArgumentException("riskShare must be above 0 and at most 1");
    }
  }
}
