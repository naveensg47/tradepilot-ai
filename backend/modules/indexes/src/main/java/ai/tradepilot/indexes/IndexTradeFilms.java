package ai.tradepilot.indexes;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * The candles around an ended paper trade, to play it back (ADR-0206). The free feed forgets short
 * candles, so an older trade is shown in longer ones.
 */
@Service
public class IndexTradeFilms {

  private static final Logger log = LoggerFactory.getLogger(IndexTradeFilms.class);

  /** Most candles a film should play. */
  private static final int MAX_CANDLES = 400;

  /** Candles shown before the film starts. */
  private static final int BACKGROUND = 40;

  /** One minute candles are asked for only this far back. */
  private static final Duration MINUTES_KEPT = Duration.ofDays(28);

  /** Trading hours of a day, for the number of candles in a period. */
  private static final Duration SESSION = Duration.ofMinutes(375);

  /** Films kept in memory: an ended trade never changes, and the feed dislikes many questions. */
  private static final int KEPT = 20;

  private final IndexCandles candles;
  private final Clock clock;
  private final Map<String, Film> made =
      new LinkedHashMap<>(KEPT, 0.75f, true) {
        private static final long serialVersionUID = 1L;

        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Film> eldest) {
          return size() > KEPT;
        }
      };

  /**
   * @param candles candle feed
   * @param clock time source
   */
  public IndexTradeFilms(IndexCandles candles, Clock clock) {
    this.candles = candles;
    this.clock = clock;
  }

  /**
   * The candles of a film.
   *
   * @param from where the film starts; earlier candles are only the background
   * @param length length of a candle
   * @param candles oldest first; empty when the feed has none that old
   * @param shortened whether shorter candles would have been better but are gone
   */
  public record Film(Instant from, Duration length, List<Candle> candles, boolean shortened) {}

  /**
   * The candles around a trade.
   *
   * @param key a name for the trade, to remember its film
   * @param feedSymbol symbol of the index in the feed
   * @param opened when it was opened
   * @param closed when it ended
   * @return the film
   */
  public Film around(String key, String feedSymbol, Instant opened, Instant closed) {
    synchronized (made) {
      Film known = made.get(key);
      if (known != null) {
        return known;
      }
    }
    Film film = build(feedSymbol, opened, closed);
    if (!film.candles().isEmpty()) {
      synchronized (made) {
        made.put(key, film);
      }
    }
    log.info("Film of paper trade {}: {} candles of {}", key, film.candles().size(), film.length());
    return film;
  }

  /** Tries the shortest fitting candle first, then longer ones. */
  private Film build(String symbol, Instant opened, Instant closed) {
    Duration held = Duration.between(opened, closed);
    Duration lead = held.compareTo(Duration.ofMinutes(30)) < 0 ? Duration.ofMinutes(30) : held;
    Instant from = opened.minus(lead.compareTo(SESSION) > 0 ? SESSION : lead);
    Instant to = closed.plus(Duration.ofMinutes(30));
    boolean shortened = false;
    for (CandleInterval size : CandleInterval.values()) {
      if (count(Duration.between(from, to), size) > MAX_CANDLES) {
        continue;
      }
      List<Candle> found = cut(read(symbol, size, from, to), from, to);
      if (!found.isEmpty() && !found.getFirst().start().isAfter(opened)) {
        return new Film(from, size.length(), found, shortened);
      }
      shortened = true;
    }
    return new Film(from, CandleInterval.D1.length(), List.of(), true);
  }

  /** About how many candles a period has, counting trading hours only. */
  private static long count(Duration span, CandleInterval size) {
    long days = span.toDays();
    Duration rest = span.minusDays(days);
    Duration open = SESSION.multipliedBy(days).plus(rest.compareTo(SESSION) > 0 ? SESSION : rest);
    return size == CandleInterval.D1 ? days : open.dividedBy(size.length());
  }

  /** Candles of one size, or none when the feed refuses. */
  private List<Candle> read(String symbol, CandleInterval size, Instant from, Instant to) {
    Supplier<List<Candle>> ask =
        size == CandleInterval.M1
            ? () ->
                from.isBefore(clock.instant().minus(MINUTES_KEPT))
                    ? List.of()
                    : candles.past(symbol, from.minus(Duration.ofDays(1)), to)
            : () -> candles.longest(symbol, size);
    try {
      return ask.get();
    } catch (RuntimeException e) {
      log.warn("Film: {} candles of {} not read: {}", size, symbol, e.getMessage());
      return List.of();
    }
  }

  /** The candles of the film with some before it. */
  private static List<Candle> cut(List<Candle> all, Instant from, Instant to) {
    List<Candle> shown = all.stream().filter(c -> c.start().isBefore(to)).toList();
    int first = 0;
    while (first < shown.size() && shown.get(first).start().isBefore(from)) {
      first++;
    }
    return shown.subList(Math.max(0, first - BACKGROUND), shown.size());
  }
}
