package ai.tradepilot.risk.discipline;

import java.math.BigDecimal;

/**
 * Every discipline limit a user can change, with its default, its allowed range and which direction
 * is stricter (ADR-0014). "Tighten now, loosen tomorrow": a change in the stricter direction
 * applies at once; a change the other way waits for the next daily reset.
 *
 * <p>Defaults are the testnet defaults. Naveen (2026-12-11, ADR-0038): risk per trade defaults to
 * 3%, and the trader may set any limit up to 50 (50% risk or daily loss, 50x leverage, 50 trades a
 * day); the defaults stay sensible, the ranges do not second-guess a manual choice.
 */
public enum DisciplineSetting {
  /** Daily loss limit in percent of equity at the daily reset. */
  DAILY_LOSS_PCT("dailyLossPct", "Daily loss limit (% of balance)", false, "3", "0.5", "50", false),
  /** Most new trades per day. */
  MAX_TRADES_PER_DAY("maxTradesPerDay", "Trades per day", false, "4", "1", "50", true),
  /** Most positions open at the same time. */
  MAX_OPEN_POSITIONS("maxOpenPositions", "Open trades at once", false, "2", "1", "50", true),
  /** Losses in a row that start a cooldown. */
  LOSS_STREAK("lossStreak", "Losses in a row before a break", false, "2", "1", "50", true),
  /** Length of the cooldown in minutes. */
  COOLDOWN_MINUTES("cooldownMinutes", "Break length (minutes)", true, "60", "15", "1440", true),
  /** Risk per trade in percent of equity; default 3%, at most 50%. */
  RISK_PCT("riskPct", "Risk per trade (% of balance)", false, "3", "0.1", "50", false),
  /** Largest position as a multiple of equity; at most 50x. */
  MAX_LEVERAGE("maxLeverage", "Maximum leverage", false, "5", "1", "50", false),
  /** Minutes before a high-impact event when new entries stop. */
  BLACKOUT_BEFORE_MINUTES(
      "blackoutBeforeMinutes", "Pause before big news (minutes)", true, "30", "0", "240", true),
  /** Minutes after a high-impact event when new entries stay stopped. */
  BLACKOUT_AFTER_MINUTES(
      "blackoutAfterMinutes", "Pause after big news (minutes)", true, "30", "0", "240", true),
  /** Lowest checklist score a signal needs (ADR-0020). */
  MIN_CHECKLIST_SCORE("minChecklistScore", "Minimum signal score", true, "60", "0", "100", true),
  /**
   * Protect a good day (ADR-0072): once today's realised profit reaches this percent of the balance
   * at the reset, the rest of the day trades smaller or stops. 0 turns it off, which is the loosest
   * value; otherwise a lower value is stricter (protection starts sooner).
   */
  GOOD_DAY_PCT(
      "goodDayPct",
      "Protect a good day once up (% of balance, 0 = off)",
      false,
      "2",
      "0",
      "50",
      false,
      true),
  /**
   * What protecting a good day does (ADR-0072): 0 = keep trading at half size, 1 = stop new trades
   * until midnight. Stopping is stricter.
   */
  GOOD_DAY_STOP(
      "goodDayStop",
      "After a good day: 0 = half size, 1 = stop for the day",
      true,
      "0",
      "0",
      "1",
      true),
  /**
   * Drawdown brake (ADR-0110): once the realised balance has fallen this percent below its best
   * level across days, the autopilot trades at half size ("Recovery mode") until half of the fall
   * is won back. 0 turns it off, which is the loosest value; otherwise a lower value is stricter
   * (the brake starts sooner).
   */
  DRAWDOWN_BRAKE_PCT(
      "drawdownBrakePct",
      "Recovery mode after a fall from the best balance (%, 0 = off)",
      false,
      "5",
      "0",
      "50",
      false,
      true);

  private final String key;
  private final String label;
  private final boolean higherIsStricter;
  private final BigDecimal defaultValue;
  private final BigDecimal min;
  private final BigDecimal max;
  private final boolean whole;
  private final boolean offAtZero;

  /**
   * @param key JSON key used by the API and the UI
   * @param label plain-language name shown to the user
   * @param higherIsStricter {@code true} if raising the value tightens the rule
   * @param defaultValue testnet default
   * @param min smallest allowed value
   * @param max largest allowed value
   * @param whole {@code true} if only whole numbers are allowed
   */
  DisciplineSetting(
      String key,
      String label,
      boolean higherIsStricter,
      String defaultValue,
      String min,
      String max,
      boolean whole) {
    this(key, label, higherIsStricter, defaultValue, min, max, whole, false);
  }

  /**
   * @param key JSON key used by the API and the UI
   * @param label plain-language name shown to the user
   * @param higherIsStricter {@code true} if raising the value tightens the rule
   * @param defaultValue testnet default
   * @param min smallest allowed value
   * @param max largest allowed value
   * @param whole {@code true} if only whole numbers are allowed
   * @param offAtZero {@code true} if 0 turns the rule off (then 0 is the loosest value)
   */
  DisciplineSetting(
      String key,
      String label,
      boolean higherIsStricter,
      String defaultValue,
      String min,
      String max,
      boolean whole,
      boolean offAtZero) {
    this.key = key;
    this.label = label;
    this.higherIsStricter = higherIsStricter;
    this.defaultValue = new BigDecimal(defaultValue);
    this.min = new BigDecimal(min);
    this.max = new BigDecimal(max);
    this.whole = whole;
    this.offAtZero = offAtZero;
  }

  /** Returns the JSON key, for example {@code dailyLossPct}. */
  public String key() {
    return key;
  }

  /** Returns the plain-language name. */
  public String label() {
    return label;
  }

  /** Returns the testnet default. */
  public BigDecimal defaultValue() {
    return defaultValue;
  }

  /** Returns the smallest allowed value. */
  public BigDecimal min() {
    return min;
  }

  /** Returns the largest allowed value. */
  public BigDecimal max() {
    return max;
  }

  /** Returns {@code true} if raising the value tightens the rule. */
  public boolean higherIsStricter() {
    return higherIsStricter;
  }

  /** Returns {@code true} if only whole numbers are allowed (counts and minutes, R04). */
  public boolean whole() {
    return whole;
  }

  /** Returns {@code true} if 0 turns the rule off, so 0 is its loosest value (ADR-0072). */
  public boolean offAtZero() {
    return offAtZero;
  }

  /**
   * Checks a requested value against the allowed range.
   *
   * @param value requested value
   * @throws IllegalArgumentException with a plain message when it is out of range or not whole
   */
  public void validate(BigDecimal value) {
    if (value == null) {
      throw new IllegalArgumentException(label + " is required");
    }
    if (value.compareTo(min) < 0 || value.compareTo(max) > 0) {
      throw new IllegalArgumentException(
          "%s must be between %s and %s"
              .formatted(label, min.toPlainString(), max.toPlainString()));
    }
    if (whole && value.stripTrailingZeros().scale() > 0) {
      throw new IllegalArgumentException(label + " must be a whole number");
    }
  }

  /**
   * Tells whether moving from {@code current} to {@code requested} makes the rule stricter.
   *
   * @param current value in force
   * @param requested new value
   * @return {@code true} for a tightening (applies now), {@code false} for a loosening or no change
   */
  public boolean isTightening(BigDecimal current, BigDecimal requested) {
    if (offAtZero) {
      boolean wasOff = current.signum() == 0;
      boolean isOff = requested.signum() == 0;
      if (wasOff || isOff) {
        // Turning the rule on tightens; turning it off loosens.
        return wasOff && !isOff;
      }
    }
    int cmp = requested.compareTo(current);
    return higherIsStricter ? cmp > 0 : cmp < 0;
  }

  /**
   * Finds a setting by its JSON key.
   *
   * @param key JSON key
   * @return the setting
   * @throws IllegalArgumentException for an unknown key
   */
  public static DisciplineSetting fromKey(String key) {
    for (DisciplineSetting s : values()) {
      if (s.key.equals(key)) {
        return s;
      }
    }
    throw new IllegalArgumentException("Unknown setting: " + key);
  }
}
