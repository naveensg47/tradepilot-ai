package ai.tradepilot.signal.filter;

import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.signal.filter.BusyHoursSettings.Session;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Tells whether the market is busy (ADR-0033): London or New York open. Outside those hours moves
 * are small, a scalp's 200-point BTC or 10-point gold target is rarely reached in time, and fees
 * eat what is left, so scalps wait. Pure logic on the configured sessions.
 */
@Component
public class BusyHours {

  private final BusyHoursSettings settings;

  /**
   * @param settings sessions and the styles that wait for them
   */
  public BusyHours(BusyHoursSettings settings) {
    this.settings = settings;
  }

  /**
   * Returns why a trade of this style waits now, or empty when it may go ahead.
   *
   * @param style the instrument's trading style
   * @param at the moment (a candle close)
   * @return a plain reason with when the next session opens, or empty
   */
  public Optional<String> quietReason(TradingStyle style, Instant at) {
    if (!settings.appliesTo(style) || !openSessions(at).isEmpty()) {
      return Optional.empty();
    }
    String names =
        settings.sessions().stream().map(Session::name).collect(Collectors.joining(" and "));
    String next =
        nextOpening(at)
            .map(o -> "; %s opens in %s".formatted(o.session().name(), plain(o.in())))
            .orElse("");
    return Optional.of(
        "Market is quiet right now (outside %s hours). Scalps wait for busy hours%s"
            .formatted(names, next));
  }

  /**
   * The sessions open at a moment.
   *
   * @param at the moment
   * @return the open sessions, possibly empty
   */
  public List<Session> openSessions(Instant at) {
    return settings.sessions().stream().filter(s -> isOpen(s, at)).toList();
  }

  /** {@code true} when the session is open at the moment, in its own city's time. */
  static boolean isOpen(Session s, Instant at) {
    ZonedDateTime local = at.atZone(s.zone());
    return s.days().contains(local.getDayOfWeek())
        && !local.toLocalTime().isBefore(s.open())
        && local.toLocalTime().isBefore(s.close());
  }

  /** The session that opens next after the moment, within a week. */
  Optional<Opening> nextOpening(Instant at) {
    return settings.sessions().stream()
        .flatMap(s -> nextOpenOf(s, at).stream())
        .min(Comparator.comparing(Opening::in));
  }

  /** When one session next opens after the moment. */
  private static Optional<Opening> nextOpenOf(Session s, Instant at) {
    LocalDate day = at.atZone(s.zone()).toLocalDate();
    for (int i = 0; i <= 7; i++) {
      LocalDate d = day.plusDays(i);
      Instant open = d.atTime(s.open()).atZone(s.zone()).toInstant();
      if (s.days().contains(d.getDayOfWeek()) && open.isAfter(at)) {
        return Optional.of(new Opening(s, Duration.between(at, open)));
      }
    }
    return Optional.empty();
  }

  /** A duration in plain words, for example {@code 3 h 20 min} or {@code 45 min}. */
  static String plain(Duration d) {
    long minutes = Math.max(1, (d.toSeconds() + 59) / 60);
    long hours = minutes / 60;
    long rest = minutes % 60;
    if (hours == 0) {
      return rest + " min";
    }
    return rest == 0 ? hours + " h" : "%d h %d min".formatted(hours, rest);
  }

  /**
   * A session's next opening.
   *
   * @param session the session
   * @param in time until it opens
   */
  record Opening(Session session, Duration in) {}
}
