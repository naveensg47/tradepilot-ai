package ai.tradepilot.signal.gameplan;

import java.time.Duration;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Morning game plan settings, bound from {@code tradepilot.signal.game-plan.*} (ADR-0080).
 *
 * @param enabled {@code true} makes the plan each morning
 * @param symbols markets the plan covers
 * @param zone time zone of {@link #at()}
 * @param at when the plan is made each day: by default 07:00 London, an hour before the London open
 *     where the day's trading starts
 * @param minRefreshGap the trader may ask for a new plan at most this often, to protect the AI
 *     budget
 */
@ConfigurationProperties("tradepilot.signal.game-plan")
public record GamePlanSettings(
    @DefaultValue("true") boolean enabled,
    @DefaultValue({"XAUTUSD", "BTCUSD"}) List<String> symbols,
    @DefaultValue("Europe/London") ZoneId zone,
    @DefaultValue("07:00") LocalTime at,
    @DefaultValue("30m") Duration minRefreshGap) {

  /** Copies the list and fills in missing values. */
  public GamePlanSettings {
    symbols = symbols == null ? List.of() : List.copyOf(symbols);
    zone = zone == null ? ZoneId.of("Europe/London") : zone;
    at = at == null ? LocalTime.of(7, 0) : at;
    minRefreshGap = minRefreshGap == null ? Duration.ofMinutes(30) : minRefreshGap;
  }

  /**
   * The defaults, for tests.
   *
   * @return gold and Bitcoin at 07:00 London, a new plan at most every 30 minutes
   */
  public static GamePlanSettings defaults() {
    return new GamePlanSettings(
        true,
        List.of("XAUTUSD", "BTCUSD"),
        ZoneId.of("Europe/London"),
        LocalTime.of(7, 0),
        Duration.ofMinutes(30));
  }
}
