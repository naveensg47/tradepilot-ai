package ai.tradepilot.context.alerts;

import java.time.Instant;
import java.util.Objects;

/**
 * One event of this week's economic calendar (ADR-0047).
 *
 * @param title name, for example "CPI m/m"
 * @param country currency, for example "USD"
 * @param time release time
 * @param impact High, Medium or Low
 * @param forecast the expected value, or blank
 * @param previous the last value, or blank
 */
public record WeekEvent(
    String title, String country, Instant time, String impact, String forecast, String previous) {

  /** Checks the required fields and blanks out missing numbers. */
  public WeekEvent {
    Objects.requireNonNull(title, "title");
    Objects.requireNonNull(country, "country");
    Objects.requireNonNull(time, "time");
    impact = impact == null ? "" : impact;
    forecast = forecast == null ? "" : forecast.strip();
    previous = previous == null ? "" : previous.strip();
  }

  /**
   * "USD CPI m/m (forecast 0.3%, previous 0.2%)".
   *
   * @return the label
   */
  public String label() {
    StringBuilder text = new StringBuilder(country).append(' ').append(title);
    if (!forecast.isEmpty() || !previous.isEmpty()) {
      text.append(" (");
      if (!forecast.isEmpty()) {
        text.append("forecast ").append(forecast);
      }
      if (!previous.isEmpty()) {
        text.append(forecast.isEmpty() ? "" : ", ").append("previous ").append(previous);
      }
      text.append(')');
    }
    return text.toString();
  }
}
