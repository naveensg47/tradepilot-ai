package ai.tradepilot.context.alerts;

import ai.tradepilot.common.schedule.SlowJobs;
import ai.tradepilot.context.http.ContextHttp;
import ai.tradepilot.context.http.FeedException;
import ai.tradepilot.context.impact.NewsImpactService;
import ai.tradepilot.context.impact.NewsSurpriseService;
import ai.tradepilot.context.inputs.MarketInput;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * This week's high-impact releases with forecasts (ADR-0047): reads the free ForexFactory export
 * every 30 minutes, raises an alert in the log before and just after each release (once per release
 * and stage), and tells the AI at each read what is coming, what was just released and how far the
 * same news moved this market in the past. The whole week also goes into the event calendar
 * (ADR-0167).
 */
@Service
@Order(30)
public class NewsAlertService implements MarketInput {

  private static final Logger log = LoggerFactory.getLogger(NewsAlertService.class);
  private static final DateTimeFormatter HOUR =
      DateTimeFormatter.ofPattern("EEE HH:mm", Locale.ROOT).withZone(ZoneOffset.UTC);

  private final ContextHttp http;
  private final NewsAlertSettings settings;
  private final JsonMapper json;
  private final WeekCalendarStore store;
  private final NewsImpactService impact;
  private final NewsSurpriseService surprises;
  private final Clock clock;
  private final AtomicReference<List<WeekEvent>> week = new AtomicReference<>(List.of());
  private final Set<String> alerted = ConcurrentHashMap.newKeySet();

  /**
   * @param http feed access
   * @param settings feed, filters and windows
   * @param json JSON reader
   * @param store puts the week into the event calendar
   * @param impact what each kind of news did in the past
   * @param surprises which way prices went when a result beat or missed its forecast
   * @param clock time source
   */
  public NewsAlertService(
      ContextHttp http,
      NewsAlertSettings settings,
      JsonMapper json,
      WeekCalendarStore store,
      NewsImpactService impact,
      NewsSurpriseService surprises,
      Clock clock) {
    this.http = http;
    this.settings = settings;
    this.json = json;
    this.store = store;
    this.impact = impact;
    this.surprises = surprises;
    this.clock = clock;
  }

  /** Reads this week's calendar again; every 30 minutes, first shortly after startup. */
  @Scheduled(
      scheduler = SlowJobs.SCHEDULER,
      initialDelayString = "${tradepilot.context.news-alerts.initial-delay:15s}",
      fixedDelayString = "${tradepilot.context.news-alerts.refresh-every:30m}")
  public void refresh() {
    if (!settings.enabled()) {
      return;
    }
    try {
      List<WeekEvent> all = parse(http.get(settings.url(), Map.of()));
      List<WeekEvent> events =
          all.stream().filter(e -> settings.impacts().contains(e.impact())).toList();
      week.set(events);
      store.save(all, clock.instant());
      log.info("Economic calendar this week: {} high-impact release(s) kept", events.size());
    } catch (FeedException | IllegalArgumentException e) {
      log.warn("Economic calendar unavailable, keeping the last copy: {}", e.getMessage());
    }
  }

  /** Raises the alerts in the log, once per release and stage; every minute. */
  @Scheduled(fixedDelayString = "${tradepilot.context.news-alerts.check-every:1m}")
  public void check() {
    for (NewsAlert a : alerts(clock.instant())) {
      String key = a.event().country() + a.event().title() + a.event().time() + a.state();
      if (alerted.add(key)) {
        log.warn("News alert {}", a.line().substring(2));
      }
    }
    if (alerted.size() > 500) {
      alerted.clear();
    }
  }

  /**
   * The alerts at a time.
   *
   * @param now the time
   * @return upcoming and just-released high-impact releases, soonest first
   */
  public List<NewsAlert> alerts(Instant now) {
    return week.get().stream()
        .map(e -> NewsAlert.of(e, now, settings.alertBefore(), settings.releasedFor()))
        .filter(Objects::nonNull)
        .sorted(Comparator.comparing(a -> a.event().time()))
        .toList();
  }

  /**
   * Releases later than the alert window but within the look-ahead.
   *
   * @param now the time
   * @return the releases, soonest first
   */
  public List<WeekEvent> later(Instant now) {
    Instant from = now.plus(settings.alertBefore());
    Instant to = now.plus(settings.lookAhead());
    return week.get().stream()
        .filter(e -> e.time().isAfter(from) && !e.time().isAfter(to))
        .sorted(Comparator.comparing(WeekEvent::time))
        .toList();
  }

  /**
   * The coming releases whose results were compared with their forecasts before.
   *
   * @param now the time
   * @return them with both sides of the forecast, soonest first
   */
  public List<NewsOutlook> outlook(Instant now) {
    return week.get().stream()
        .filter(e -> e.country().equals("USD") && e.time().isAfter(now))
        .map(e ->
            new NewsOutlook(
                e.title(), e.time(), e.forecast(), e.previous(), surprises.of(e.title())))
        .filter(o -> !o.effects().isEmpty())
        .sorted(Comparator.comparing(NewsOutlook::time))
        .toList();
  }

  /** {@inheritDoc} */
  @Override
  public String name() {
    return "news alerts";
  }

  /** {@inheritDoc} */
  @Override
  public List<String> lines(String symbol, Instant now) {
    if (!settings.enabled()) {
      return List.of();
    }
    List<String> lines = new ArrayList<>();
    // One release often has several titles (CPI and core CPI), so its past is told once.
    Set<String> past = new LinkedHashSet<>();
    for (NewsAlert a : alerts(now)) {
      lines.add(a.line());
      if (a.event().country().equals("USD")) {
        impact.line(a.event().title(), symbol).ifPresent(past::add);
      }
    }
    lines.addAll(past);
    List<WeekEvent> later = later(now);
    Stream.concat(alerts(now).stream().map(NewsAlert::event), later.stream())
        .filter(e -> e.country().equals("USD"))
        .forEach(e -> {
          String sides = surprises.line(e.title(), symbol);
          if (!sides.isEmpty()) {
            lines.add(
                "- what the result did to this market before, "
                    + e.label()
                    + ": "
                    + sides
                    + ". The result is unknown until the release: plan both sides, do not enter"
                    + " ahead of it on this");
          }
        });
    if (!later.isEmpty()) {
      lines.add(
          "- high-impact releases later (UTC): "
              + String.join(
                  "; ", later.stream().map(e -> HOUR.format(e.time()) + " " + e.label()).toList()));
    }
    return lines;
  }

  /**
   * Parses the export: {@code [{"title":"CPI
   * m/m","country":"USD","date":"2026-12-10T08:30:00-05:00",
   * "impact":"High","forecast":"0.3%","previous":"0.2%"}]}, keeping only the configured countries.
   *
   * @param body response body
   * @return the events, by time
   * @throws IllegalArgumentException when the answer is not a list
   */
  List<WeekEvent> parse(byte[] body) {
    JsonNode root = json.readTree(body);
    if (!root.isArray()) {
      throw new IllegalArgumentException("calendar answer is not a list");
    }
    List<WeekEvent> events = new ArrayList<>();
    for (JsonNode n : root) {
      String country = n.path("country").asString("");
      String impact = n.path("impact").asString("");
      if (!settings.countries().contains(country)) {
        continue;
      }
      try {
        events.add(
            new WeekEvent(
                n.path("title").asString(""),
                country,
                OffsetDateTime.parse(n.path("date").asString("")).toInstant(),
                impact,
                n.path("forecast").asString(""),
                n.path("previous").asString("")));
      } catch (DateTimeParseException e) {
        log.debug("Calendar event skipped (bad date): {}", n);
      }
    }
    events.sort(Comparator.comparing(WeekEvent::time));
    return List.copyOf(events);
  }
}
