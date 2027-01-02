package ai.tradepilot.indexes;

import ai.tradepilot.context.http.ContextHttp;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Candles from Yahoo Finance's free chart endpoint, no key. Answers are kept for some seconds, so
 * the trade finder and every open page share one read.
 */
@Component
public class YahooIndexCandles implements IndexCandles {

  private static final Logger log = LoggerFactory.getLogger(YahooIndexCandles.class);

  /** Pause after a failed read, so a feed that refuses us is not pressed harder. */
  private static final Duration PAUSE = Duration.ofMinutes(1);

  /** Longest period of one minute candles the feed gives in one answer. */
  private static final Duration PART = Duration.ofDays(7);

  private final ContextHttp http;
  private final IndexOptionSettings settings;
  private final JsonMapper json;
  private final Clock clock;
  private final ConcurrentHashMap<String, Stored> stored = new ConcurrentHashMap<>();

  /** An answer and until when it is used. */
  private record Stored(List<Candle> candles, Instant until) {}

  /**
   * @param http feed access
   * @param settings the endpoint
   * @param json JSON reader
   * @param clock time source
   */
  public YahooIndexCandles(
      ContextHttp http, IndexOptionSettings settings, JsonMapper json, Clock clock) {
    this.http = http;
    this.settings = settings;
    this.json = json;
    this.clock = clock;
  }

  /** {@inheritDoc} */
  @Override
  public List<Candle> candles(String feedSymbol, CandleInterval interval) {
    Stored answer =
        stored.compute(
            feedSymbol + interval,
            (key, before) ->
                before != null && clock.instant().isBefore(before.until())
                    ? before
                    : read(feedSymbol, interval, before));
    if (answer.candles().isEmpty()) {
      throw new IllegalStateException("No candles of " + feedSymbol + " could be read");
    }
    return answer.candles();
  }

  /** {@inheritDoc} */
  @Override
  public List<Candle> past(String feedSymbol, Instant from, Instant to) {
    List<Candle> all = new ArrayList<>();
    for (Instant start = from; start.isBefore(to); start = start.plus(PART)) {
      Instant end = start.plus(PART).isBefore(to) ? start.plus(PART) : to;
      String url =
          settings
              .urlTemplate()
              .replace("{symbol}", URLEncoder.encode(feedSymbol, StandardCharsets.UTF_8))
              .replace("{interval}", CandleInterval.M1.code())
              .replace(
                  "range={range}",
                  "period1=%d&period2=%d".formatted(start.getEpochSecond(), end.getEpochSecond()));
      // The feed adds its newest price to every answer, however old the period is.
      Instant first = start;
      parse(http.getAs(url, YahooIndexPrices.AGENT), CandleInterval.M1).stream()
          .filter(c -> !c.start().isBefore(first) && c.start().isBefore(end))
          .forEach(all::add);
    }
    return List.copyOf(all);
  }

  /** {@inheritDoc} */
  @Override
  public List<Candle> longest(String feedSymbol, CandleInterval interval) {
    return ask(feedSymbol, interval, interval.longest());
  }

  /** One question to the feed for a range that ends now. */
  private List<Candle> ask(String feedSymbol, CandleInterval interval, String range) {
    String url =
        settings
            .urlTemplate()
            .replace("{symbol}", URLEncoder.encode(feedSymbol, StandardCharsets.UTF_8))
            .replace("{interval}", interval.code())
            .replace("{range}", range);
    return parse(http.getAs(url, YahooIndexPrices.AGENT), interval);
  }

  /** Asks the feed; after a failure the older candles stay, and their times show their age. */
  private Stored read(String feedSymbol, CandleInterval interval, Stored before) {
    try {
      List<Candle> candles = ask(feedSymbol, interval, interval.range());
      return new Stored(candles, clock.instant().plus(interval.keep()));
    } catch (RuntimeException e) {
      log.warn("{} {} candles not read: {}", feedSymbol, interval.code(), e.getMessage());
      return new Stored(before == null ? List.of() : before.candles(), clock.instant().plus(PAUSE));
    }
  }

  /**
   * Reads the answer: candles with a missing price are left out, parts of one candle are joined and
   * anything outside trading hours is dropped.
   *
   * @param body response body
   * @param interval length of a candle
   * @return candles, oldest first
   */
  List<Candle> parse(byte[] body, CandleInterval interval) {
    JsonNode result = json.readTree(body).path("chart").path("result").path(0);
    JsonNode times = result.path("timestamp");
    JsonNode quote = result.path("indicators").path("quote").path(0);
    TreeMap<Instant, Candle> candles = new TreeMap<>();
    for (int i = 0; i < times.size(); i++) {
      double open = quote.path("open").path(i).asDouble(0);
      double high = quote.path("high").path(i).asDouble(0);
      double low = quote.path("low").path(i).asDouble(0);
      double close = quote.path("close").path(i).asDouble(0);
      Instant at = Instant.ofEpochSecond(times.get(i).asLong());
      LocalTime time = at.atZone(TradingDays.INDIA).toLocalTime();
      if (open <= 0
          || high <= 0
          || low <= 0
          || close <= 0
          || time.isBefore(TradingDays.OPEN)
          || interval != CandleInterval.D1 && !time.isBefore(TradingDays.CLOSE)) {
        continue;
      }
      Instant start = interval.startOf(at);
      candles.merge(start, new Candle(start, open, high, low, close), Candle::with);
    }
    return List.copyOf(candles.values());
  }
}
