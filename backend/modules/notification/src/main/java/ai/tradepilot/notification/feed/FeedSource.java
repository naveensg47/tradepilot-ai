package ai.tradepilot.notification.feed;

/** The streams the alert poller follows; each keeps its own row in {@code alert_cursor}. */
public enum FeedSource {
  /** Trade fills, target hits and closes ({@code trade_event}). */
  TRADE_STEPS,
  /** Kill switch, lockouts and cooldowns ({@code discipline_event}). */
  DISCIPLINE,
  /** Ready trades armed ({@code ready_trade} by id). */
  READY_ARMED,
  /** Ready trades fired ({@code ready_trade} by time it fired). */
  READY_FIRED,
  /** Morning reports ({@code daily_review}). */
  REVIEWS,
  /**
   * Adopted strategies replaced, stopped or with a suggested replacement ({@code strategy_health}).
   */
  STRATEGY_HEALTH,
  /** Reviews of trades that just closed ({@code trade_review}). */
  TRADE_REVIEWS,
  /** Trials of new strategies that ended by themselves ({@code strategy_trial} by time ended). */
  TRIALS_PASSED,
  /**
   * Trials that go on because practice lost too much. Each trial has its own mark instead of one
   * cursor, because they are not found in a fixed order.
   */
  TRIALS_EXTENDED
}
