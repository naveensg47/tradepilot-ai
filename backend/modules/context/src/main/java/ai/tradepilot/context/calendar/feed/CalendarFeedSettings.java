package ai.tradepilot.context.calendar.feed;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Automatic economic calendar, under {@code tradepilot.context.calendar-feed} (ADR-0028). The
 * provider is financecalendar.com, whose free key allows 10 calls a day and 100 a month, so the
 * sync is spaced to stay well inside that.
 *
 * @param apiKey free key from financecalendar.com; blank turns the feed off (manual entry still
 *     works)
 * @param url weekly endpoint
 * @param countries country codes to fetch, one call per country and week
 * @param impact lowest impact level to fetch ({@code high} keeps calls and rows small)
 * @param refreshEvery a sync is skipped when the last successful one is younger than this, also
 *     across restarts
 * @param lockBefore stored events closer than this are never changed by a sync
 */
@ConfigurationProperties("tradepilot.context.calendar-feed")
public record CalendarFeedSettings(
    @DefaultValue("") String apiKey,
    @DefaultValue("https://www.financecalendar.com/wp-json/fc/v1/week") String url,
    @DefaultValue("US") List<String> countries,
    @DefaultValue("high") String impact,
    @DefaultValue("12h") Duration refreshEvery,
    @DefaultValue("2h") Duration lockBefore) {

  /** Normalises a missing key and country list. */
  public CalendarFeedSettings {
    apiKey = apiKey == null ? "" : apiKey.strip();
    countries = countries == null ? List.of() : List.copyOf(countries);
  }

  /** Returns {@code true} when a key is configured. */
  public boolean enabled() {
    return !apiKey.isEmpty() && !countries.isEmpty();
  }
}
