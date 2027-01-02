package ai.tradepilot.context.closed;

import ai.tradepilot.context.http.ContextHttp;
import ai.tradepilot.context.http.FeedException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Hourly prices of the last week from Yahoo's free chart endpoint. A failed read keeps the last
 * good answer and is not tried again at once, so an open page never hammers the feed.
 */
@Component
public class WorldPrices {

  private static final Logger log = LoggerFactory.getLogger(WorldPrices.class);

  /** Yahoo refuses longer names (HTTP 429), see {@code YahooIndexPrices}. */
  private static final String AGENT = "Mozilla/5.0";

  private static final Duration HOUR = Duration.ofHours(1);

  private final ContextHttp http;
  private final WorldPriceSettings settings;
  private final JsonMapper json;
  private final Clock clock;
  private final Map<WorldMarket, Loaded> loaded = new EnumMap<>(WorldMarket.class);

  /**
   * @param http feed access
   * @param settings endpoint and how long an answer is kept
   * @param json JSON reader
   * @param clock time source
   */
  public WorldPrices(ContextHttp http, WorldPriceSettings settings, JsonMapper json, Clock clock) {
    this.http = http;
    this.settings = settings;
    this.json = json;
    this.clock = clock;
  }

  /**
   * A price at the end of an hour.
   *
   * @param at end of the hour, or now for the running one
   * @param close the price
   */
  public record Price(Instant at, double close) {}

  /** One market's answer. */
  private record Loaded(Instant at, List<Price> prices) {}

  /**
   * How far a market moved since a moment.
   *
   * @param percent the move
   * @param at time of its newest price
   */
  public record Move(double percent, Instant at) {}

  /**
   * How far a market moved since a moment.
   *
   * @param market the market
   * @param from the moment
   * @return the move, or empty when a price is missing
   */
  public Optional<Move> since(WorldMarket market, Instant from) {
    List<Price> prices = prices(market);
    return prices.stream()
        .filter(p -> !p.at().isAfter(from))
        .reduce((a, b) -> b)
        .map(then ->
            new Move((prices.getLast().close() / then.close() - 1) * 100, prices.getLast().at()));
  }

  /** The kept prices, read again when they are old. */
  private synchronized List<Price> prices(WorldMarket market) {
    Instant now = clock.instant();
    Loaded kept = loaded.get(market);
    if (!settings.enabled() || (kept != null && now.isBefore(kept.at().plus(settings.keep())))) {
      return kept == null ? List.of() : kept.prices();
    }
    List<Price> prices = kept == null ? List.of() : kept.prices();
    try {
      String symbol = URLEncoder.encode(market.symbol(), StandardCharsets.UTF_8);
      prices = parse(http.getAs(settings.urlTemplate().replace("{symbol}", symbol), AGENT), now);
    } catch (FeedException | JacksonException e) {
      log.warn("Prices of {} unavailable, keeping the last ones: {}", market, e.getMessage());
    }
    loaded.put(market, new Loaded(now, prices));
    return prices;
  }

  /** Reads the answer; hours without a price are left out. */
  private List<Price> parse(byte[] body, Instant now) {
    JsonNode result = json.readTree(body).path("chart").path("result").path(0);
    JsonNode times = result.path("timestamp");
    JsonNode closes = result.path("indicators").path("quote").path(0).path("close");
    List<Price> out = new ArrayList<>();
    for (int i = 0; i < times.size(); i++) {
      if (closes.path(i).isNumber() && closes.path(i).asDouble() > 0) {
        Instant end = Instant.ofEpochSecond(times.get(i).asLong()).plus(HOUR);
        out.add(new Price(end.isAfter(now) ? now : end, closes.path(i).asDouble()));
      }
    }
    return out;
  }
}
