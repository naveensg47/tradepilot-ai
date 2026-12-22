package ai.tradepilot.risk.quiet;

/** What the autopilot does on a market holiday (ADR-0119), picked by the trader in Settings. */
public enum HolidayMode {
  /** Pause when nearly nobody trades (Christmas Day, New Year's Day), half size on thin days. */
  AUTO,
  /** Keep trading on every holiday, at half size. */
  HALF_SIZE,
  /** No new trades on any holiday. */
  PAUSE,
  /** Holidays are treated like any other day. */
  OFF;

  /**
   * What this choice does on a holiday.
   *
   * @param kind how quiet the day is
   * @return the action, or {@code null} when nothing changes
   */
  HolidayAction actionOn(MarketHoliday.Kind kind) {
    return switch (this) {
      case AUTO -> kind == MarketHoliday.Kind.SHUT ? HolidayAction.PAUSE : HolidayAction.HALF_SIZE;
      case HALF_SIZE -> HolidayAction.HALF_SIZE;
      case PAUSE -> HolidayAction.PAUSE;
      case OFF -> null;
    };
  }
}
