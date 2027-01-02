package ai.tradepilot.context.news;

import ai.tradepilot.common.domain.MarketNews;
import ai.tradepilot.common.domain.NewsHeadline;
import ai.tradepilot.common.domain.UpcomingEvent;
import ai.tradepilot.common.schedule.SlowJobs;
import ai.tradepilot.context.calendar.EventCalendar;
import ai.tradepilot.context.http.ContextHttp;
import ai.tradepilot.context.http.FeedException;
import ai.tradepilot.context.sentiment.FearGreedService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Keeps the latest headlines from the configured feeds and answers "what is the news around this
 * instrument?" (Phase 3b, ADR-0028).
 *
 * <p>Feeds are read on a schedule, never while a decision waits, so a slow publisher can never
 * delay a trade. A feed that fails keeps its last good headlines and logs a warning; news is
 * context, and missing news never blocks a decision.
 */
@Service
public class NewsService {

  private static final Logger log = LoggerFactory.getLogger(NewsService.class);

  /** Publishers' clocks run a little ahead at times; later than this is a bad date. */
  private static final Duration CLOCK_SKEW = Duration.ofMinutes(5);

  private final ContextHttp http;
  private final NewsSettings settings;
  private final FearGreedService fearGreed;
  private final EventCalendar calendar;
  private final Clock clock;
  private final Map<String, List<NewsHeadline>> byFeed = new ConcurrentHashMap<>();
  private final Map<String, List<Pattern>> patterns;

  /**
   * @param http feed access
   * @param settings feeds and keywords
   * @param fearGreed the crypto Fear and Greed Index
   * @param calendar scheduled events, for the ones coming up
   * @param clock time source for the age limit
   */
  public NewsService(
      ContextHttp http,
      NewsSettings settings,
      FearGreedService fearGreed,
      EventCalendar calendar,
      Clock clock) {
    this.http = http;
    this.settings = settings;
    this.fearGreed = fearGreed;
    this.calendar = calendar;
    this.clock = clock;
    this.patterns = compile(settings.keywords());
  }

  /** Reads every feed again; runs on {@code refresh-every}, first shortly after startup. */
  @Scheduled(
      scheduler = SlowJobs.SCHEDULER,
      initialDelayString = "${tradepilot.context.news.initial-delay:20s}",
      fixedDelayString = "${tradepilot.context.news.refresh-every:10m}")
  public void refresh() {
    if (!settings.enabled()) {
      return;
    }
    int total = 0;
    for (NewsSettings.Feed feed : settings.feeds()) {
      try {
        List<NewsHeadline> headlines =
            FeedParser.parse(http.get(feed.url(), Map.of()), feed.name());
        byFeed.put(feed.name(), headlines);
        total += headlines.size();
        log.debug("News feed {}: {} headline(s)", feed.name(), headlines.size());
      } catch (FeedException e) {
        log.warn(
            "News feed {} unavailable, keeping its last headlines: {}",
            feed.name(),
            e.getMessage());
      }
    }
    log.info("News refreshed: {} headline(s) from {} feed(s)", total, settings.feeds().size());
  }

  /**
   * The news around one instrument now: recent headlines that mention it, newest first, and the
   * Fear and Greed Index where it applies.
   *
   * @param symbol instrument symbol
   * @return the news, possibly empty
   */
  public MarketNews forSymbol(String symbol) {
    return new MarketNews(
        headlines(symbol), fearGreed.forSymbol(symbol).orElse(null), upcomingEvents());
  }

  /**
   * Every headline of every feed since a moment, whatever it is about.
   *
   * @param from the moment
   * @return headlines, newest first
   */
  public List<NewsHeadline> since(Instant from) {
    Instant newest = clock.instant().plus(CLOCK_SKEW);
    return byFeed.values().stream()
        .flatMap(List::stream)
        .filter(h -> !h.publishedAt().isBefore(from) && !h.publishedAt().isAfter(newest))
        .sorted(Comparator.comparing(NewsHeadline::publishedAt).reversed())
        .toList();
  }

  /** High-impact events within the event horizon; a calendar failure only means none. */
  List<UpcomingEvent> upcomingEvents() {
    Instant now = clock.instant();
    try {
      return calendar.highImpactBetween(now, now.plus(settings.eventHorizon())).stream()
          .map(e -> new UpcomingEvent(e.title(), e.eventTime()))
          .toList();
    } catch (DataAccessException e) {
      log.warn("Upcoming events unavailable for the AI context: {}", e.getMessage());
      return List.of();
    }
  }

  /** Matching headlines within the age limit, deduplicated by title. */
  List<NewsHeadline> headlines(String symbol) {
    List<Pattern> words = patterns.get(symbol);
    if (words == null || words.isEmpty()) {
      return List.of();
    }
    Instant now = clock.instant();
    Instant oldest = now.minus(settings.maxAge());
    Instant newest = now.plus(CLOCK_SKEW);
    List<NewsHeadline> all = new ArrayList<>();
    byFeed.values().forEach(all::addAll);
    all.sort(Comparator.comparing(NewsHeadline::publishedAt).reversed());
    Set<String> seen = new HashSet<>();
    List<NewsHeadline> out = new ArrayList<>();
    for (NewsHeadline h : all) {
      if (h.publishedAt().isBefore(oldest) || h.publishedAt().isAfter(newest)) {
        continue;
      }
      if (words.stream().noneMatch(p -> p.matcher(h.title()).find())) {
        continue;
      }
      if (seen.add(h.title().toLowerCase(Locale.ROOT))) {
        out.add(h);
      }
      if (out.size() == settings.maxHeadlines()) {
        break;
      }
    }
    return out;
  }

  /** Whole-word, case-insensitive patterns per instrument. */
  private static Map<String, List<Pattern>> compile(Map<String, List<String>> keywords) {
    Map<String, List<Pattern>> out = new ConcurrentHashMap<>();
    keywords.forEach((symbol, words) ->
        out.put(
            symbol,
            words.stream()
                .map(w ->
                    Pattern.compile(
                        "\\b" + Pattern.quote(w.strip()) + "\\b", Pattern.CASE_INSENSITIVE))
                .toList()));
    return out;
  }
}
