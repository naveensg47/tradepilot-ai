package ai.tradepilot.indexes;

import ai.tradepilot.indexes.IndexSuggestion.State;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Suggests trades on Nifty 50 and Sensex and follows them on paper (ADR-0195).
 *
 * <p>After each trading day the rule looks at that day's close. A suggestion is stored before the
 * next open, starts at that open, and ends at its stop or target. Nothing is sent to a broker and
 * the AI is not asked.
 */
@Service
public class IndexAdvisor {

  private static final Logger log = LoggerFactory.getLogger(IndexAdvisor.class);

  private final IndexPrices prices;
  private final IndexSettings settings;
  private final IndexSuggestionRepository repository;
  private final ApplicationEventPublisher events;
  private final Clock clock;
  private final TradingDays tradingDays;
  private final IndexRule rule;

  /** What the newest check of each market found. */
  private final Map<String, MarketView> views = new ConcurrentHashMap<>();

  /**
   * @param prices daily prices
   * @param settings markets and the rule's numbers
   * @param repository stored suggestions
   * @param events tells other modules, for example for a Telegram message
   * @param clock time source
   */
  public IndexAdvisor(
      IndexPrices prices,
      IndexSettings settings,
      IndexSuggestionRepository repository,
      ApplicationEventPublisher events,
      Clock clock) {
    this.prices = prices;
    this.settings = settings;
    this.repository = repository;
    this.events = events;
    this.clock = clock;
    this.tradingDays = new TradingDays(settings.holidays());
    this.rule = new IndexRule(settings);
  }

  /**
   * What is known about one index.
   *
   * @param market the index
   * @param last newest price, or {@code null} before the first successful read
   * @param lastDay trading day of that price, or {@code null}
   * @param checkedAt when prices were last read, or {@code null}
   * @param buyAbove a daily close above this makes a buy, or {@code null}
   * @param sellBelow a daily close below this makes a sell, or {@code null}
   * @param note what the newest check found
   */
  public record MarketView(
      IndexSettings.Market market,
      BigDecimal last,
      LocalDate lastDay,
      Instant checkedAt,
      BigDecimal buyAbove,
      BigDecimal sellBelow,
      String note) {

    /** The same view with another note. */
    private MarketView noting(String text) {
      return new MarketView(market, last, lastDay, checkedAt, buyAbove, sellBelow, text);
    }
  }

  /**
   * @return whether suggestions are made at all
   */
  public boolean enabled() {
    return settings.enabled();
  }

  /**
   * The followed indexes and what the newest check found.
   *
   * @return one entry per index, in configured order
   */
  public List<MarketView> markets() {
    return settings.markets().stream().map(this::view).toList();
  }

  /**
   * Every suggestion ever made.
   *
   * @return newest first
   */
  public List<IndexSuggestion> suggestions() {
    return repository.all();
  }

  /**
   * Reads prices and brings every market up to date; one failing market leaves the other alone. On
   * a cron, not a fixed delay: Spring then runs it on a thread of its own, so a slow feed never
   * holds up the Bitcoin and gold jobs.
   */
  @Scheduled(cron = "${tradepilot.indexes.refresh-cron:30 */5 * * * *}")
  public void refresh() {
    if (!settings.enabled()) {
      return;
    }
    for (IndexSettings.Market market : settings.markets()) {
      if (upToDate(market)) {
        continue;
      }
      try {
        check(market);
      } catch (RuntimeException e) {
        views.put(
            market.key(),
            view(market).noting("Prices could not be read. The app tries again in a few minutes."));
        log.warn("{} not checked: {}", market.name(), e.getMessage());
      }
    }
  }

  /**
   * Whether nothing can have changed since the last read: the market has not opened again, and that
   * read already had the final prices of the last trading day. Saves the free feed needless reads
   * at night and on weekends.
   */
  private boolean upToDate(IndexSettings.Market market) {
    MarketView view = view(market);
    Instant now = clock.instant();
    LocalDate last = tradingDays.lastOver(now);
    return view.checkedAt() != null
        && last.equals(view.lastDay())
        && tradingDays.isOver(last, view.checkedAt())
        && now.isBefore(tradingDays.nextOpen(last));
  }

  /** The stored view of a market, or an empty one before its first check. */
  private MarketView view(IndexSettings.Market market) {
    return views.getOrDefault(
        market.key(),
        new MarketView(market, null, null, null, null, null, "Waiting for the first prices."));
  }

  /** Follows the live suggestion, then lets the rule judge the newest full day. */
  private void check(IndexSettings.Market market) {
    Instant now = clock.instant();
    List<DayBar> days =
        prices.days(market.feedSymbol()).stream()
            .filter(d -> !settings.holidays().contains(d.day()))
            .toList();
    List<DayBar> full = days.stream().filter(d -> tradingDays.isOver(d.day(), now)).toList();
    Optional<IndexSuggestion> live =
        follow(market, days.stream().filter(d -> tradingDays.hasOpened(d.day(), now)).toList());
    String note = live.isPresent() ? "One suggestion at a time." : judge(market, full, now);
    Optional<IndexRule.StartPrices> start = rule.startPrices(full);
    DayBar newest = days.getLast();
    views.put(
        market.key(),
        new MarketView(
            market,
            newest.close(),
            newest.day(),
            now,
            start.map(IndexRule.StartPrices::buyAbove).orElse(null),
            start.map(IndexRule.StartPrices::sellBelow).orElse(null),
            note));
  }

  /**
   * Applies the days since the signal to the live suggestion; returns it while it is still live.
   */
  private Optional<IndexSuggestion> follow(IndexSettings.Market market, List<DayBar> days) {
    Optional<IndexSuggestion> live = repository.live(market.key());
    if (live.isEmpty()) {
      return live;
    }
    IndexSuggestion before = live.get();
    IndexSuggestion after = before;
    for (DayBar day : days) {
      after = after.after(day, settings);
    }
    if (after.state() != before.state()) {
      repository.update(after);
      announce(market, after);
    }
    return Optional.of(after).filter(s -> s.state().live());
  }

  /** Makes a suggestion when the newest full day calls for one; returns what it found. */
  private String judge(IndexSettings.Market market, List<DayBar> full, Instant now) {
    if (full.size() < settings.daysNeeded()) {
      return "Not enough price history yet.";
    }
    LocalDate day = full.getLast().day();
    if (day.isBefore(tradingDays.lastOver(now))) {
      return "The feed does not have the last trading day yet.";
    }
    Optional<Side> side = rule.signal(full);
    if (side.isEmpty()) {
      return "Waiting for a daily close beyond one of these prices.";
    }
    if (!now.isBefore(tradingDays.nextOpen(day))) {
      return "The last daily close went beyond its price, but the market has opened since, so it is too late"
          + " for that one.";
    }
    BigDecimal stop = rule.stopPoints(full);
    BigDecimal target = stop.multiply(settings.targetShare()).setScale(2, RoundingMode.HALF_UP);
    repository
        .add(
            new IndexSuggestion(
                null,
                market.key(),
                day,
                side.get(),
                State.WAITING,
                stop,
                target,
                market.lotSize(),
                null,
                null,
                null,
                null,
                null,
                now))
        .ifPresent(s -> announce(market, s));
    return "A new suggestion starts at the next open.";
  }

  /** Logs a change and tells the other modules. */
  private void announce(IndexSettings.Market market, IndexSuggestion s) {
    log.info(
        "Index suggestion #{} {} {} is {}: entry {} stop {} target {} exit {}",
        s.id(),
        market.key(),
        s.side(),
        s.state(),
        s.entry(),
        s.stop(),
        s.target(),
        s.exit());
    events.publishEvent(new IndexSuggestionEvent(market.name(), s));
  }
}
