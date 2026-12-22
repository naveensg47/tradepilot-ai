package ai.tradepilot.risk.quiet;

import java.util.Objects;

/**
 * The trader's switches for quiet markets.
 *
 * <p><b>Table {@code quiet_market}</b> (Flyway V69). Why it exists: the choices made in Settings
 * must survive a restart. One row; no row means {@link #defaults()}.
 *
 * @param holidayMode what to do on market holidays (ADR-0119)
 * @param weekendPrep close losing or flat gold trades and tighten winners before gold's weekend
 *     close (ADR-0120)
 * @param scalpToSwing let the last part of a strong scalp run on as a swing (ADR-0121)
 */
public record QuietMarketSettings(
    HolidayMode holidayMode, boolean weekendPrep, boolean scalpToSwing) {

  /** Requires a holiday mode. */
  public QuietMarketSettings {
    Objects.requireNonNull(holidayMode, "holidayMode");
  }

  /** Everything on, holidays on automatic. */
  public static QuietMarketSettings defaults() {
    return new QuietMarketSettings(HolidayMode.AUTO, true, true);
  }
}
