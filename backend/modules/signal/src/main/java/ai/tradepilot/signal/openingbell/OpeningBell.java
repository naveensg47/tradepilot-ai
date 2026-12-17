package ai.tradepilot.signal.openingbell;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.CandleRepository;
import ai.tradepilot.signal.openingbell.OpeningBellSettings.Session;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * The opening-bell setup (ADR-0074). At each 5 minute close in the minutes after a London or New
 * York open it reads the stored real-market candles with {@link OpeningRangeReader}; a breakout or
 * fake-out makes the AI read the market at once ({@code AiLedRead}), with the range and the
 * suggested plan in its brief. It also tells the Autopilot page where each open stands today.
 *
 * <p>Stateless: everything is worked out from the stored candles, so it survives restarts.
 */
@Component
public class OpeningBell {

  private static final Logger log = LoggerFactory.getLogger(OpeningBell.class);
  private static final Timeframe FRAME = Timeframe.M5;
  private static final DateTimeFormatter HHMM =
      DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT).withZone(ZoneOffset.UTC);

  private final OpeningBellSettings settings;
  private final CandleRepository candles;
  private final Clock clock;

  /**
   * @param settings opens, range and window lengths, rules
   * @param candles stored candles (real market by default, ADR-0034)
   * @param clock time source
   */
  public OpeningBell(OpeningBellSettings settings, CandleRepository candles, Clock clock) {
    this.settings = settings;
    this.candles = candles;
    this.clock = clock;
  }

  /**
   * The settings.
   *
   * @return opens, lengths and rules
   */
  public OpeningBellSettings settings() {
    return settings;
  }

  /**
   * The setup made by the 5 minute candle that closed at {@code closeTime}, if any.
   *
   * @param symbol instrument
   * @param closeTime close time of the candle that just closed
   * @return the setup, or empty
   */
  public Optional<OpeningBellSetup> at(String symbol, Instant closeTime) {
    if (!settings.covers(symbol)) {
      return Optional.empty();
    }
    for (Session s : settings.sessions()) {
      Optional<Instant> opens = openOf(s, closeTime);
      if (opens.isEmpty()) {
        continue;
      }
      Instant rangeEnd = opens.get().plus(Duration.ofMinutes(settings.rangeMinutes()));
      Instant windowEnd = rangeEnd.plus(Duration.ofMinutes(settings.windowMinutes()));
      if (!closeTime.isAfter(rangeEnd) || closeTime.isAfter(windowEnd)) {
        continue;
      }
      Optional<Parts> parts = parts(symbol, opens.get(), rangeEnd, closeTime);
      if (parts.isEmpty()) {
        continue;
      }
      List<Candle> window = parts.get().window();
      if (window.isEmpty()
          || !window.getLast().closeTime().equals(closeTime)
          || contiguous(window, rangeEnd) < window.size()) {
        // IR-19: a missing or late bar would make an older candle look like the newest one, so
        // the same setup could fire twice, or a fake-out could be judged against the wrong
        // candle. Unknown is not a signal.
        log.debug(
            "Opening bell: {} {} window has a missing bar up to {}; no trigger",
            symbol,
            s.name(),
            closeTime);
        continue;
      }
      Optional<OpeningBellSetup> setup =
          OpeningRangeReader.read(
              s.name(), opens.get(), parts.get().range(), parts.get().window(), settings);
      if (setup.isPresent()) {
        OpeningBellSetup b = setup.get();
        log.info(
            "{} {}: {} (range {} to {}, setup {}); the AI reads the market now",
            symbol,
            s.name(),
            b.headline(),
            b.rangeLow().toPlainString(),
            b.rangeHigh().toPlainString(),
            b.key());
        return setup;
      }
    }
    return Optional.empty();
  }

  /**
   * The opening-bell block of the AI's brief for a setup at this close, or an empty string.
   *
   * @param symbol instrument
   * @param closeTime close time of the candle that just closed
   * @return plain lines for the prompt
   */
  public String describe(String symbol, Instant closeTime) {
    return at(symbol, closeTime).map(OpeningBell::brief).orElse("");
  }

  /**
   * Where each open stands today for an instrument, for the Autopilot page.
   *
   * @param symbol instrument
   * @return one row per open, in the order configured
   */
  public List<OpenStatus> today(String symbol) {
    Instant now = clock.instant();
    List<OpenStatus> rows = new ArrayList<>();
    if (!settings.covers(symbol)) {
      return rows;
    }
    for (Session s : settings.sessions()) {
      Optional<Instant> opens = nextOrCurrentOpen(s, now);
      if (opens.isEmpty()) {
        continue;
      }
      Instant open = opens.get();
      Instant rangeEnd = open.plus(Duration.ofMinutes(settings.rangeMinutes()));
      Instant windowEnd = rangeEnd.plus(Duration.ofMinutes(settings.windowMinutes()));
      BigDecimal high = null;
      BigDecimal low = null;
      List<OpeningBellSetup> setups = new ArrayList<>();
      if (now.isAfter(rangeEnd)) {
        Instant upTo = now.isBefore(windowEnd) ? FRAME.floor(now) : windowEnd;
        Optional<Parts> parts = parts(symbol, open, rangeEnd, upTo);
        if (parts.isPresent()) {
          BigDecimal[] b = OpeningRangeReader.bounds(parts.get().range()).orElseThrow();
          high = b[0];
          low = b[1];
          List<Candle> window = parts.get().window();
          // Only up to the first missing bar: after a gap the order of events is unknown.
          int known = contiguous(window, rangeEnd);
          for (int i = 1; i <= known; i++) {
            OpeningRangeReader.read(
                    s.name(), open, parts.get().range(), window.subList(0, i), settings)
                .ifPresent(setups::add);
          }
        }
      }
      rows.add(
          new OpenStatus(
              symbol,
              s.name(),
              open,
              rangeEnd,
              windowEnd,
              phase(now, open, rangeEnd, windowEnd),
              high,
              low,
              setups));
    }
    return rows;
  }

  /** The open's phase now. */
  /**
   * How many window candles, from the first, follow each other with no missing 5m bar (IR-19).
   *
   * @param window the candles after the range, oldest first
   * @param rangeEnd when the window starts; the first candle must open then
   * @return the length of the unbroken run from the start, 0 when the first bar is missing
   */
  static int contiguous(List<Candle> window, Instant rangeEnd) {
    Instant expected = rangeEnd;
    for (int i = 0; i < window.size(); i++) {
      if (!window.get(i).openTime().equals(expected)) {
        return i;
      }
      expected = expected.plus(FRAME.duration());
    }
    return window.size();
  }

  private static Phase phase(Instant now, Instant open, Instant rangeEnd, Instant windowEnd) {
    if (now.isBefore(open)) {
      return Phase.WAITING;
    }
    if (now.isBefore(rangeEnd)) {
      return Phase.MARKING_RANGE;
    }
    return now.isBefore(windowEnd) ? Phase.WATCHING : Phase.DONE;
  }

  /** Today's open of a session (in its city's calendar), or empty on a day it does not open. */
  private static Optional<Instant> openOf(Session s, Instant at) {
    ZonedDateTime local = at.atZone(s.zone());
    if (!s.days().contains(local.getDayOfWeek())) {
      return Optional.empty();
    }
    return Optional.of(local.toLocalDate().atTime(s.open()).atZone(s.zone()).toInstant());
  }

  /**
   * The open shown on the page: today's while its window has not ended, else the next one within a
   * week.
   */
  private Optional<Instant> nextOrCurrentOpen(Session s, Instant now) {
    Duration tail = Duration.ofMinutes(settings.rangeMinutes() + settings.windowMinutes());
    ZonedDateTime local = now.atZone(s.zone());
    for (int day = 0; day <= 7; day++) {
      ZonedDateTime candidate = local.toLocalDate().plusDays(day).atTime(s.open()).atZone(s.zone());
      if (s.days().contains(candidate.getDayOfWeek())
          && candidate.toInstant().plus(tail).isAfter(now)) {
        return Optional.of(candidate.toInstant());
      }
    }
    return Optional.empty();
  }

  /**
   * The open's stored 5 minute candles up to {@code upTo} (exclusive close), split into the range
   * and the window; empty when a range candle is missing.
   */
  private Optional<Parts> parts(String symbol, Instant open, Instant rangeEnd, Instant upTo) {
    int needed = settings.rangeMinutes() / 5 + settings.windowMinutes() / 5 + 1;
    List<Candle> stored;
    try {
      stored = candles.findLatest(symbol, FRAME, upTo, needed);
    } catch (RuntimeException e) {
      log.warn("Opening bell: {} 5m candles unavailable: {}", symbol, e.getMessage());
      return Optional.empty();
    }
    List<Candle> range =
        stored.stream()
            .filter(c -> !c.openTime().isBefore(open) && c.openTime().isBefore(rangeEnd))
            .toList();
    List<Candle> window = stored.stream().filter(c -> !c.openTime().isBefore(rangeEnd)).toList();
    if (range.size() < settings.rangeMinutes() / 5) {
      log.debug(
          "Opening bell: {} range from {} incomplete ({} candles)", symbol, open, range.size());
      return Optional.empty();
    }
    return Optional.of(new Parts(range, window));
  }

  /** The prompt block for a setup. */
  static String brief(OpeningBellSetup b) {
    boolean up = b.direction() == Direction.LONG;
    String what =
        switch (b.kind()) {
          case BREAKOUT ->
              "this 5m candle closed %s the range with a strong body: a clean breakout"
                  .formatted(up ? "above" : "below");
          case FAKEOUT ->
              "price went %s the range and this 5m candle closed back inside with a strong body:"
                      .formatted(up ? "below" : "above")
                  + " a fake-out";
        };
    return f(
        "Opening bell (%s, %s UTC): the first minutes after an open move fastest, so code asked"
            + " you now instead of at the next regular read.%n"
            + "- opening range: high %s, low %s (%s points)%n"
            + "- %s%n"
            + "- code's suggested plan: %s at the close %s, stop %s, TP1 %s, TP2 %s; adjust it to"
            + " the levels you see, or stay out when a level is right in the way or big news is"
            + " minutes away%n"
            + "- label it %s%n",
        b.session(),
        HHMM.format(b.opensAt()),
        p(b.rangeHigh()),
        p(b.rangeLow()),
        p(b.height()),
        what,
        up ? "buy" : "sell",
        p(b.entry()),
        p(b.stop()),
        p(b.target1()),
        p(b.target2()),
        b.kind() == OpeningBellKind.BREAKOUT ? "OPENING_BREAKOUT" : "OPENING_FAKEOUT");
  }

  /** A price with at most two decimals. */
  private static String p(BigDecimal v) {
    return v.setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
  }

  /** Formats with a fixed locale so decimals always use a dot. */
  private static String f(String pattern, Object... args) {
    return String.format(Locale.ROOT, pattern, args);
  }

  /** The range's and the window's candles. */
  private record Parts(List<Candle> range, List<Candle> window) {}

  /** Where an open stands. */
  public enum Phase {
    /** Not open yet today. */
    WAITING,
    /** Open; the range's minutes are running. */
    MARKING_RANGE,
    /** Range set; watching for a breakout or a fake-out. */
    WATCHING,
    /** The window has ended. */
    DONE
  }

  /**
   * One open today, for the Autopilot page.
   *
   * @param symbol instrument
   * @param session the open's name
   * @param opensAt when it opens
   * @param rangeEndsAt when the range is set
   * @param windowEndsAt when setups stop
   * @param phase where it stands now
   * @param rangeHigh range high once set, else {@code null}
   * @param rangeLow range low once set, else {@code null}
   * @param setups setups found so far, oldest first
   */
  public record OpenStatus(
      String symbol,
      String session,
      Instant opensAt,
      Instant rangeEndsAt,
      Instant windowEndsAt,
      Phase phase,
      BigDecimal rangeHigh,
      BigDecimal rangeLow,
      List<OpeningBellSetup> setups) {}
}
