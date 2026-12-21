package ai.tradepilot.risk.discipline;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.EnumMap;
import java.util.Map;

/**
 * One account's discipline limits in force, keyed by {@link DisciplineSetting}. Immutable; {@link
 * #with} returns a changed copy. Typed getters keep calling code readable.
 *
 * @param values a value for every setting
 */
public record DisciplineSettings(Map<DisciplineSetting, BigDecimal> values) {

  /** Requires a valid value for every setting and makes the map unmodifiable. */
  public DisciplineSettings {
    EnumMap<DisciplineSetting, BigDecimal> copy = new EnumMap<>(DisciplineSetting.class);
    for (DisciplineSetting s : DisciplineSetting.values()) {
      BigDecimal v = values.get(s);
      s.validate(v);
      copy.put(s, v);
    }
    values = Collections.unmodifiableMap(copy);
  }

  /** Returns the testnet defaults (HLD "Discipline layer"). */
  public static DisciplineSettings defaults() {
    EnumMap<DisciplineSetting, BigDecimal> map = new EnumMap<>(DisciplineSetting.class);
    for (DisciplineSetting s : DisciplineSetting.values()) {
      map.put(s, s.defaultValue());
    }
    return new DisciplineSettings(map);
  }

  /** Returns the value of one setting. */
  public BigDecimal get(DisciplineSetting setting) {
    return values.get(setting);
  }

  /**
   * Returns a copy with one value changed.
   *
   * @param setting which setting
   * @param value new value, validated
   * @return the changed copy
   */
  public DisciplineSettings with(DisciplineSetting setting, BigDecimal value) {
    EnumMap<DisciplineSetting, BigDecimal> map = new EnumMap<>(values);
    map.put(setting, value);
    return new DisciplineSettings(map);
  }

  /** Daily loss limit in percent of equity at the reset. */
  public BigDecimal dailyLossPct() {
    return get(DisciplineSetting.DAILY_LOSS_PCT);
  }

  /** Most new trades per day. */
  public int maxTradesPerDay() {
    return get(DisciplineSetting.MAX_TRADES_PER_DAY).intValue();
  }

  /** Most positions open at once. */
  public int maxOpenPositions() {
    return get(DisciplineSetting.MAX_OPEN_POSITIONS).intValue();
  }

  /** Losses in a row that start a cooldown. */
  public int lossStreak() {
    return get(DisciplineSetting.LOSS_STREAK).intValue();
  }

  /** Cooldown length in minutes. */
  public int cooldownMinutes() {
    return get(DisciplineSetting.COOLDOWN_MINUTES).intValue();
  }

  /** Risk per trade in percent of equity. */
  public BigDecimal riskPct() {
    return get(DisciplineSetting.RISK_PCT);
  }

  /** Largest position as a multiple of equity. */
  public BigDecimal maxLeverage() {
    return get(DisciplineSetting.MAX_LEVERAGE);
  }

  /** Minutes before a high-impact event when entries stop. */
  public int blackoutBeforeMinutes() {
    return get(DisciplineSetting.BLACKOUT_BEFORE_MINUTES).intValue();
  }

  /** Minutes after a high-impact event when entries stay stopped. */
  public int blackoutAfterMinutes() {
    return get(DisciplineSetting.BLACKOUT_AFTER_MINUTES).intValue();
  }

  /** Lowest checklist score a signal needs. */
  public int minChecklistScore() {
    return get(DisciplineSetting.MIN_CHECKLIST_SCORE).intValue();
  }

  /**
   * Today's gain, in percent of the balance at the reset, at which a good day is protected
   * (ADR-0072); 0 when off.
   */
  public BigDecimal goodDayPct() {
    return get(DisciplineSetting.GOOD_DAY_PCT);
  }

  /** {@code true} when a good day stops new trades; {@code false} when it halves the size. */
  public boolean goodDayStops() {
    return get(DisciplineSetting.GOOD_DAY_STOP).signum() > 0;
  }

  /**
   * Fall from the best realised balance, in percent, at which Recovery mode starts (ADR-0110); 0
   * when off.
   */
  public BigDecimal drawdownBrakePct() {
    return get(DisciplineSetting.DRAWDOWN_BRAKE_PCT);
  }
}
