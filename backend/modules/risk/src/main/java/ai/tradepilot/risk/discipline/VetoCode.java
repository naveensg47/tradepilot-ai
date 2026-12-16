package ai.tradepilot.risk.discipline;

/** Why the pre-trade gate refused a trade. Stored with every check. */
public enum VetoCode {
  /** The kill switch holds. */
  KILLED,
  /** Daily loss limit or trade count reached. */
  LOCKED_FOR_DAY,
  /** Prices lag or stopped. */
  PAUSED,
  /** A high-impact event is close. */
  BLACKOUT,
  /** A break after losses in a row. */
  COOLDOWN,
  /** As many trades open as allowed. */
  MAX_OPEN_POSITIONS,
  /** A trade on this instrument is already open. */
  ALREADY_IN_TRADE,
  /** The signal's checklist score is below the account's minimum. */
  LOW_SCORE,
  /** Too long since the candle closed: the setup is out of date. */
  STALE_DECISION,
  /** No recent live price for the instrument. */
  NO_LIVE_PRICE,
  /** Open trades on the same bet (ADR-0061) already use the whole shared risk cap. */
  SHARED_RISK,
  /** Exchange mode, but the app has not yet checked the exchange clean (ADR-0068). */
  EXCHANGE_NOT_VERIFIED,
  /**
   * The risk left after every cap, share and overlay rounds to zero (IR-05, ADR-0077): there is no
   * positive size to trade, so the trade is refused instead of failing on the way to the database.
   */
  RISK_TOO_SMALL;

  /**
   * The veto that a non-active state causes.
   *
   * @param state a blocking state
   * @return the matching code
   * @throws IllegalArgumentException for {@link DisciplineState#ACTIVE}
   */
  public static VetoCode of(DisciplineState state) {
    return switch (state) {
      case KILLED -> KILLED;
      case LOCKED_FOR_DAY -> LOCKED_FOR_DAY;
      case PAUSED -> PAUSED;
      case BLACKOUT -> BLACKOUT;
      case COOLDOWN -> COOLDOWN;
      case ACTIVE -> throw new IllegalArgumentException("ACTIVE does not veto");
    };
  }
}
