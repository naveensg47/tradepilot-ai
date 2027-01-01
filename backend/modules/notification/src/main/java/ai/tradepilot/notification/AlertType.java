package ai.tradepilot.notification;

import java.util.Arrays;
import java.util.Locale;

/**
 * The kinds of alert the trader can switch on or off one by one in Settings › Alerts.
 *
 * <p>The keys are stored in table {@code alert_preference} and used by the API, so they must not
 * change once released.
 */
public enum AlertType {
  /** The entry filled: a trade is now open. */
  TRADE_OPENED("tradeOpened", "Trade opened", "When an entry fills and a trade is open.", true),
  /** Target 1 or Target 2 reached: part of the trade was banked. */
  TARGET_HIT("targetHit", "Target reached", "When Target 1 or Target 2 is reached.", true),
  /** The trade ended: final target, stop, break-even, trailing stop, time stop or by hand. */
  TRADE_CLOSED(
      "tradeClosed", "Trade closed", "When a trade ends, with the result after fees.", true),
  /** The AI armed a ready trade that waits for a trigger price. Often several an hour. */
  READY_ARMED(
      "readyArmed",
      "Ready trade waiting",
      "When the AI sets a trade to enter at a trigger price. Can be several an hour.",
      false),
  /** The price came near a waiting trade's trigger (ADR-0152). */
  READY_NEAR(
      "readyNear",
      "Price near a waiting trade",
      "A heads-up shortly before a waiting trade may start. At most once an hour and 6 a day for"
          + " each market.",
      true),
  /** A ready trade's trigger traded and the entry was sent. */
  READY_FIRED(
      "readyFired", "Ready trade fired", "When a waiting trade's trigger is reached.", true),
  /** Price reached a level the trader drew on the chart (ADR-0111). */
  LEVEL_REACHED(
      "levelReached",
      "Your chart level reached",
      "When price reaches a level you drew on the chart. At most once every 30 minutes per level.",
      true),
  /** The 06:30 morning report from the nightly review. */
  MORNING_REPORT("morningReport", "Morning report", "The 06:30 review of yesterday.", true),
  /** Before trading starts: the AI's game plan for the day (ADR-0080). */
  GAME_PLAN(
      "gamePlan",
      "Morning game plan",
      "Before the London open: which way the AI leans, the key prices and today's news times.",
      true),
  /** Sunday 20:00: the week's calls replayed under other rules (ADR-0058). */
  WHAT_IF(
      "whatIf",
      "Weekly what-if",
      "Sunday evening: which rules would have earned more on the week's calls.",
      true),
  /** Kill switch, locked for the day, a cooldown, and trading allowed again. */
  DISCIPLINE(
      "discipline",
      "Safety stops",
      "Kill switch, daily limit reached, a break after losses, and when trading is allowed again.",
      true),
  /**
   * Delta cannot be reached or disagrees, or live prices stopped, for longer than a minute; the
   * computer slept (ADR-0133); or a missing stop-loss was put back (ADR-0155).
   */
  OUTAGE(
      "outage",
      "Delta or price problems",
      "When new trades pause because Delta or live prices have a problem, when it clears,"
          + " when a missing stop-loss is put back, and after your Mac slept.",
      true),
  /** A Nifty 50 or Sensex suggestion was made, started or ended on paper (ADR-0195). */
  INDEX_SUGGESTION(
      "indexSuggestion",
      "Nifty and Sensex suggestions",
      "When a trade on Nifty 50 or Sensex is suggested, starts, and reaches its target or stop."
          + " Paper only.",
      true),
  /**
   * The daily check replaced or stopped an adopted strategy that stopped working (ADR-0067), or a
   * new strategy's trial ended or goes on (ADR-0157).
   */
  STRATEGY_HEALTH(
      "strategyHealth",
      "Strategy check",
      "When the morning check replaces or stops a strategy that stopped working, and when a new"
          + " strategy's trial ends or has to go on.",
      true);

  private final String key;
  private final String label;
  private final String description;
  private final boolean onByDefault;

  /**
   * @param key stable key used by the API and the database
   * @param label short name shown in Settings
   * @param description one plain sentence shown under the label
   * @param onByDefault whether the alert is on before the trader changes it
   */
  AlertType(String key, String label, String description, boolean onByDefault) {
    this.key = key;
    this.label = label;
    this.description = description;
    this.onByDefault = onByDefault;
  }

  /**
   * @return stable key used by the API and the database
   */
  public String key() {
    return key;
  }

  /**
   * @return short name shown in Settings
   */
  public String label() {
    return label;
  }

  /**
   * @return one plain sentence shown under the label
   */
  public String description() {
    return description;
  }

  /**
   * @return whether the alert is on before the trader changes it
   */
  public boolean onByDefault() {
    return onByDefault;
  }

  /**
   * Whether this alert is unusual enough to wake the trader in sleep mode (ADR-0052): safety stops
   * and Delta or price problems. Everything else waits for the wake-up summary.
   *
   * @return {@code true} when it is sent even while asleep
   */
  public boolean unusual() {
    return this == DISCIPLINE || this == OUTAGE;
  }

  /**
   * Finds a type by its key, ignoring case.
   *
   * @param key the key, for example {@code tradeOpened}
   * @return the type
   * @throws IllegalArgumentException for an unknown key
   */
  public static AlertType fromKey(String key) {
    String wanted = key == null ? "" : key.toLowerCase(Locale.ROOT);
    return Arrays.stream(values())
        .filter(t -> t.key.toLowerCase(Locale.ROOT).equals(wanted))
        .findFirst()
        .orElseThrow(() -> new IllegalArgumentException("Unknown alert type: " + key));
  }
}
