package ai.tradepilot.risk.discipline;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * The safer limits that apply while the trader is asleep or away (ADR-0020 section 4, ADR-0052).
 * Applied on top of the account's own settings, never stored, so the trader's settings are
 * unchanged when sleep mode ends.
 *
 * <ul>
 *   <li>risk per trade halved (never below the setting's minimum);
 *   <li>at most one open trade;
 *   <li>minimum signal score 15 points higher (at most 100);
 *   <li>the break after losses one hour longer, so no new trade in the hour after a break ends.
 * </ul>
 */
public final class SleepOverlay {

  /** Extra points on the minimum score while asleep. */
  static final int EXTRA_SCORE = 15;

  /** Extra break minutes after losses while asleep. */
  static final int EXTRA_BREAK_MINUTES = 60;

  private SleepOverlay() {}

  /**
   * The settings in force while asleep.
   *
   * @param s the account's own settings
   * @return the safer copy
   */
  public static DisciplineSettings apply(DisciplineSettings s) {
    BigDecimal halfRisk =
        s.riskPct()
            .divide(BigDecimal.TWO, 2, RoundingMode.DOWN)
            .max(DisciplineSetting.RISK_PCT.min());
    return s.with(DisciplineSetting.RISK_PCT, halfRisk)
        .with(DisciplineSetting.MAX_OPEN_POSITIONS, BigDecimal.ONE)
        .with(
            DisciplineSetting.MIN_CHECKLIST_SCORE,
            BigDecimal.valueOf(Math.min(100, s.minChecklistScore() + EXTRA_SCORE)))
        .with(
            DisciplineSetting.COOLDOWN_MINUTES,
            BigDecimal.valueOf(s.cooldownMinutes() + EXTRA_BREAK_MINUTES)
                .min(DisciplineSetting.COOLDOWN_MINUTES.max()));
  }
}
