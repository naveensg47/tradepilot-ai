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
  MIN_CHECKLIST_SCORE("minChecklistScore", "Minimum signal score", true, "60", "0", "100", true);

  private final String key;
  private final String label;
  private final boolean higherIsStricter;
  private final BigDecimal defaultValue;
  private final BigDecimal min;
  private final BigDecimal max;
  private final boolean whole;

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
    this.key = key;
    this.label = label;
    this.higherIsStricter = higherIsStricter;
    this.defaultValue = new BigDecimal(defaultValue);
    this.min = new BigDecimal(min);
    this.max = new BigDecimal(max);
    this.whole = whole;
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
