package ai.tradepilot.signal.afternews;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.context.calendar.EconomicEvent;
import ai.tradepilot.context.calendar.EventCalendar;
import ai.tradepilot.marketdata.CandleRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * The after-the-news setup (ADR-0078). Up to now the autopilot only stayed out around big news.
 * After a high-impact release, the 5 minute candle the news came out in is the spike; at each later
 * 5 minute close within {@link AfterNewsSettings#windowMinutes()} it reads the stored real-market
 * candles with {@link NewsSpikeReader}. A follow-through or a reversal makes the AI read the market
 * at once ({@code AiLedRead}), with the spike and the suggested plan in its brief.
 *
 * <p>It never lifts a limit: the trader's own "pause after big news" still applies to every trade,
 * so with a 30 minute pause the earliest after-news trade is 30 minutes after the release.
 *
 * <p>Stateless: everything is worked out from the calendar and the stored candles, so it survives
 * restarts.
 */
@Component
public class AfterNews {

  private static final Logger log = LoggerFactory.getLogger(AfterNews.class);
  private static final Timeframe FRAME = Timeframe.M5;
  private static final Duration LOOK_AHEAD = Duration.ofHours(24);
  private static final int MAX_EVENTS = 6;
  private static final DateTimeFormatter HHMM =
      DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT).withZone(ZoneOffset.UTC);

  private final AfterNewsSettings settings;
  private final EventCalendar calendar;
  private final CandleRepository candles;
  private final Clock clock;

  /**
   * @param settings window and spike rules
   * @param calendar scheduled high-impact news
   * @param candles stored candles (real market by default, ADR-0034)
   * @param clock time source
   */
  public AfterNews(
      AfterNewsSettings settings, EventCalendar calendar, CandleRepository candles, Clock clock) {
    this.settings = settings;
    this.calendar = calendar;
    this.candles = candles;
    this.clock = clock;
  }

  /**
   * The settings.
   *
   * @return window and spike rules
   */
  public AfterNewsSettings settings() {
    return settings;
  }

  /**
   * The setup made by the 5 minute candle that closed at {@code closeTime}, if any.
   *
   * @param symbol instrument
   * @param closeTime close time of the candle that just closed
   * @return the setup, or empty
   */
  public Optional<AfterNewsSetup> at(String symbol, Instant closeTime) {
    if (!settings.covers(symbol)) {
      return Optional.empty();
    }
    for (EconomicEvent e : releasedBefore(closeTime)) {
      Instant spikeOpen = FRAME.floor(e.eventTime());
      Instant spikeClose = spikeOpen.plus(FRAME.duration());
      Instant windowEnd = e.eventTime().plus(Duration.ofMinutes(settings.windowMinutes()));
      if (!closeTime.isAfter(spikeClose) || closeTime.isAfter(windowEnd)) {
        continue;
      }
      Optional<Parts> parts = parts(symbol, spikeOpen, closeTime);
      if (parts.isEmpty() || !parts.get().spikeCounts()) {
        continue;
      }
      Optional<AfterNewsSetup> setup =
          NewsSpikeReader.read(
              e.title(), e.eventTime(), parts.get().spike(), parts.get().after(), settings);
      if (setup.isPresent()) {
        AfterNewsSetup s = setup.get();
        log.info(
            "{} after {}: {} (spike {} to {}); the AI reads the market now",
            symbol,
            e.title(),
            s.headline(),
            p(s.spikeLow()),
            p(s.spikeHigh()));
        return setup;
      }
    }
    return Optional.empty();
  }

  /**
   * The after-the-news block of the AI's brief for a setup at this close, or an empty string.
   *
   * @param symbol instrument
   * @param closeTime close time of the candle that just closed
   * @return plain lines for the prompt
   */
  public String describe(String symbol, Instant closeTime) {
    return at(symbol, closeTime).map(AfterNews::brief).orElse("");
  }

  /**
   * The high-impact releases from the last window to the next 24 hours and where each stands for an
   * instrument, for the Autopilot page.
   *
   * @param symbol instrument
   * @return one row per release, oldest first
   */
  public List<ReleaseStatus> today(String symbol) {
    List<ReleaseStatus> rows = new ArrayList<>();
    if (!settings.covers(symbol)) {
      return rows;
    }
    Instant now = clock.instant();
    Duration window = Duration.ofMinutes(settings.windowMinutes());
    List<EconomicEvent> events;
    try {
      events = calendar.highImpactBetween(now.minus(window), now.plus(LOOK_AHEAD));
    } catch (RuntimeException ex) {
      log.warn("After the news: calendar unavailable: {}", ex.getMessage());
      return rows;
    }
    for (EconomicEvent e : events.stream().limit(MAX_EVENTS).toList()) {
      Instant spikeOpen = FRAME.floor(e.eventTime());
      Instant spikeClose = spikeOpen.plus(FRAME.duration());
      Instant windowEnd = e.eventTime().plus(window);
      Phase phase =
          now.isBefore(e.eventTime())
              ? Phase.WAITING
              : now.isBefore(spikeClose)
                  ? Phase.SPIKE
                  : now.isBefore(windowEnd) ? Phase.WATCHING : Phase.DONE;
      BigDecimal high = null;
      BigDecimal low = null;
      Boolean moved = null;
      List<AfterNewsSetup> setups = new ArrayList<>();
      if (!now.isBefore(spikeClose)) {
        Instant upTo = now.isBefore(windowEnd) ? FRAME.floor(now) : FRAME.floor(windowEnd);
        Optional<Parts> parts = parts(symbol, spikeOpen, upTo);
        if (parts.isPresent()) {
          high = parts.get().spike().high();
          low = parts.get().spike().low();
          moved = parts.get().spikeCounts();
          List<Candle> after = parts.get().after();
          for (int i = 1; moved && i <= after.size(); i++) {
            NewsSpikeReader.read(
                    e.title(), e.eventTime(), parts.get().spike(), after.subList(0, i), settings)
                .ifPresent(setups::add);
          }
        }
      }
      rows.add(
          new ReleaseStatus(
              symbol,
              e.title(),
              e.eventTime(),
              spikeClose,
              windowEnd,
              phase,
              high,
              low,
              moved,
              setups));
    }
    return rows;
  }

  /** High-impact releases whose window may still be open at this close. */
  private List<EconomicEvent> releasedBefore(Instant closeTime) {
    try {
      return calendar.highImpactBetween(
          closeTime.minus(Duration.ofMinutes(settings.windowMinutes())),
          closeTime.minus(FRAME.duration()));
    } catch (RuntimeException e) {
      log.warn("After the news: calendar unavailable: {}", e.getMessage());
      return List.of();
    }
  }

  /**
   * The spike candle, the candles after it up to {@code upTo} (exclusive close) and the candles
   * before it; empty when the spike candle is missing.
   */
  private Optional<Parts> parts(String symbol, Instant spikeOpen, Instant upTo) {
    int needed = settings.baselineCandles() + settings.windowMinutes() / 5 + 2;
    List<Candle> stored;
    try {
      stored = candles.findLatest(symbol, FRAME, upTo, needed);
    } catch (RuntimeException e) {
      log.warn("After the news: {} 5m candles unavailable: {}", symbol, e.getMessage());
      return Optional.empty();
    }
    Optional<Candle> spike =
        stored.stream().filter(c -> c.openTime().equals(spikeOpen)).findFirst();
    if (spike.isEmpty()) {
      log.debug("After the news: {} has no 5m candle at {}", symbol, spikeOpen);
      return Optional.empty();
    }
    List<Candle> before = stored.stream().filter(c -> c.openTime().isBefore(spikeOpen)).toList();
    before = before.subList(Math.max(0, before.size() - settings.baselineCandles()), before.size());
    List<Candle> after = stored.stream().filter(c -> c.openTime().isAfter(spikeOpen)).toList();
    return Optional.of(
        new Parts(spike.get(), after, NewsSpikeReader.isSpike(spike.get(), before, settings)));
  }

  /** The prompt block for a setup. */
  static String brief(AfterNewsSetup s) {
    boolean up = s.direction() == Direction.LONG;
    String what =
        switch (s.kind()) {
          case FOLLOW_THROUGH ->
              ("the news spike went %s and this 5m candle closed beyond it with a strong body:"
                      + " the move is carrying on")
                  .formatted(s.spikeUp() ? "up" : "down");
          case REVERSAL ->
              ("the news spike went %s, and this 5m candle closed back beyond where it started"
                      + " with a strong body: the market rejected the news move")
                  .formatted(s.spikeUp() ? "up" : "down");
        };
    return f(
        "After the news (%s, released %s UTC): the biggest moves of the week often come right"
            + " after a release, once the first 5 minute spike has settled, so code asked you now"
            + " instead of at the next regular read.%n"
            + "- news spike: high %s, low %s (%s points)%n"
            + "- %s%n"
            + "- code's suggested plan: %s at the close %s, stop %s, TP1 %s, TP2 %s; adjust it to"
            + " the levels you see, or stay out when the move is already stretched or a level is"
            + " right in the way%n"
            + "- label it %s%n",
        s.event(),
        HHMM.format(s.releasedAt()),
        p(s.spikeHigh()),
        p(s.spikeLow()),
        p(s.spikeSize()),
        what,
        up ? "buy" : "sell",
        p(s.entry()),
        p(s.stop()),
        p(s.target1()),
        p(s.target2()),
        s.kind() == AfterNewsKind.FOLLOW_THROUGH ? "NEWS_FOLLOW_THROUGH" : "NEWS_REVERSAL");
  }

  /** A price with at most two decimals. */
  private static String p(BigDecimal v) {
    return v.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
  }

  /** Formats with a fixed locale so decimals always use a dot. */
  private static String f(String pattern, Object... args) {
    return String.format(Locale.ROOT, pattern, args);
  }

  /** The spike, the candles after it and whether the spike was big enough. */
  private record Parts(Candle spike, List<Candle> after, boolean spikeCounts) {}

  /** Where a release stands. */
  public enum Phase {
    /** Not out yet. */
    WAITING,
    /** Out; the first 5 minute candle (the spike) is still running. */
    SPIKE,
    /** Spike closed; watching for a follow-through or a reversal. */
    WATCHING,
    /** The window has ended. */
    DONE
  }

  /**
   * One release, for the Autopilot page.
   *
   * @param symbol instrument
   * @param event the release's title
   * @param releasedAt when it comes out
   * @param spikeEndsAt when the first 5 minute candle closes
   * @param windowEndsAt when setups stop
   * @param phase where it stands now
   * @param spikeHigh spike high once closed, else {@code null}
   * @param spikeLow spike low once closed, else {@code null}
   * @param moved whether the spike was big enough to trade after, {@code null} until known
   * @param setups setups found so far, oldest first
   */
  public record ReleaseStatus(
      String symbol,
      String event,
      Instant releasedAt,
      Instant spikeEndsAt,
      Instant windowEndsAt,
      Phase phase,
      BigDecimal spikeHigh,
      BigDecimal spikeLow,
      Boolean moved,
      List<AfterNewsSetup> setups) {}
}
