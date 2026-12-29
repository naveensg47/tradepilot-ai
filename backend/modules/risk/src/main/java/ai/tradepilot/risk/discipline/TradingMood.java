package ai.tradepilot.risk.discipline;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * A ready-made set of limits the trader picks with one tap (ADR-0132): how much a trade risks, how
 * many trades a day, how good a signal must be, and when the safety modes step in.
 *
 * <p>A mood is only a shortcut for typing these values in Settings › Discipline. Nothing about it
 * is stored: the account "is in" a mood while its limits match it, and changing one by hand simply
 * makes it the trader's own mix. Limits a mood does not name (daily loss, leverage, open trades,
 * breaks, news pauses) are never touched, and neither are sleep mode, holidays or weekends.
 *
 * <p>No mood risks more than 3% per trade, because signals never ask for more ({@code
 * tradepilot.signal.risk-pct}): a higher number would promise a size no trade reaches.
 */
public enum TradingMood {
  /** Small trades, few of them, strong signals only, and a good day is locked in. */
  CALM(
      "Calm",
      "Small trades, only the stronger signals, and it stops for the day once you are well up.",
      limits("1", "3", "75", "2", "1", "3")),
  /** Medium size, the app's usual signal score and safety levels. */
  BALANCED(
      "Balanced",
      "Medium trades on the usual signals, going to half size after a good day or a bad run.",
      limits("2", "6", "60", "3", "0", "5")),
  /** Full size, more trades, weaker signals allowed and later safety modes. */
  BOLD(
      "Bold",
      "Full-size trades and more of them. Bigger wins, but also bigger losses.",
      limits("3", "10", "50", "5", "0", "10"));

  private final String title;
  private final String line;
  private final Map<DisciplineSetting, BigDecimal> limits;

  /**
   * @param title name shown to the trader
   * @param line one plain sentence on what the mood means
   * @param limits the limits it sets
   */
  TradingMood(String title, String line, Map<DisciplineSetting, BigDecimal> limits) {
    this.title = title;
    this.line = line;
    this.limits = Collections.unmodifiableMap(limits);
  }

  /** Builds a mood's limits, in the order the preview lists them. */
  private static Map<DisciplineSetting, BigDecimal> limits(
      String risk, String trades, String score, String goodDay, String goodDayStop, String brake) {
    Map<DisciplineSetting, BigDecimal> map = new EnumMap<>(DisciplineSetting.class);
    map.put(DisciplineSetting.RISK_PCT, new BigDecimal(risk));
    map.put(DisciplineSetting.MAX_TRADES_PER_DAY, new BigDecimal(trades));
    map.put(DisciplineSetting.MIN_CHECKLIST_SCORE, new BigDecimal(score));
    map.put(DisciplineSetting.GOOD_DAY_PCT, new BigDecimal(goodDay));
    map.put(DisciplineSetting.GOOD_DAY_STOP, new BigDecimal(goodDayStop));
    map.put(DisciplineSetting.DRAWDOWN_BRAKE_PCT, new BigDecimal(brake));
    return map;
  }

  /** Returns the name shown to the trader. */
  public String title() {
    return title;
  }

  /** Returns the one-sentence explanation. */
  public String line() {
    return line;
  }

  /** Returns the limits this mood sets; limits left out stay as they are. */
  public Map<DisciplineSetting, BigDecimal> limits() {
    return limits;
  }

  /**
   * Tells whether every limit of this mood already has its value.
   *
   * @param settings limits to compare
   * @return {@code true} when they all match
   */
  public boolean matches(DisciplineSettings settings) {
    return limits.entrySet().stream()
        .allMatch(e -> settings.get(e.getKey()).compareTo(e.getValue()) == 0);
  }

  /**
   * The mood these limits add up to.
   *
   * @param settings limits to compare
   * @return the mood, or empty when they are the trader's own mix
   */
  public static Optional<TradingMood> of(DisciplineSettings settings) {
    for (TradingMood mood : values()) {
      if (mood.matches(settings)) {
        return Optional.of(mood);
      }
    }
    return Optional.empty();
  }

  /**
   * What picking this mood would change, without changing anything. Mirrors {@link
   * DisciplineSettingsService#update}: stricter applies now, looser waits for the reset, and the
   * value in force withdraws a waiting change.
   *
   * @param current limits in force
   * @param pending looser values waiting for the reset
   * @return one entry per limit that would change; empty when the mood is already picked
   */
  public List<Change> preview(DisciplineSettings current, List<PendingSettingChange> pending) {
    DisciplineSettings asked = withPending(current, pending);
    List<Change> changes = new ArrayList<>();
    for (DisciplineSetting setting : DisciplineSetting.values()) {
      BigDecimal target = limits.get(setting);
      if (target == null || target.compareTo(asked.get(setting)) == 0) {
        continue;
      }
      BigDecimal from = current.get(setting);
      Effect effect =
          target.compareTo(from) == 0
              ? Effect.WITHDRAWS_WAITING
              : setting.isTightening(from, target) ? Effect.NOW : Effect.AT_RESET;
      changes.add(new Change(setting, from, target, effect));
    }
    return changes;
  }

  /**
   * The limits as the trader last asked for them: those in force with the waiting ones on top.
   *
   * @param current limits in force
   * @param pending looser values waiting for the reset
   * @return the combined limits
   */
  public static DisciplineSettings withPending(
      DisciplineSettings current, List<PendingSettingChange> pending) {
    DisciplineSettings asked = current;
    for (PendingSettingChange p : pending) {
      asked = asked.with(p.setting(), p.newValue());
    }
    return asked;
  }

  /** When a change of one limit takes effect. */
  public enum Effect {
    /** Stricter: at once. */
    NOW,
    /** Looser: at the next daily reset (ADR-0014). */
    AT_RESET,
    /** The value in force is kept, and a looser one that was waiting is dropped. */
    WITHDRAWS_WAITING
  }

  /**
   * One limit a mood would change.
   *
   * @param setting which limit
   * @param from value in force
   * @param to the mood's value
   * @param effect when it takes effect
   */
  public record Change(DisciplineSetting setting, BigDecimal from, BigDecimal to, Effect effect) {}
}
