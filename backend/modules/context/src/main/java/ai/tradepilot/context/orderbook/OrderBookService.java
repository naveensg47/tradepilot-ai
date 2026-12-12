package ai.tradepilot.context.orderbook;

import ai.tradepilot.context.http.ContextHttp;
import ai.tradepilot.context.http.FeedException;
import ai.tradepilot.context.inputs.MarketInput;
import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads Delta's public real-market order book (ADR-0047) and tells the AI where liquidity rests:
 * which side is heavier near the price and where the biggest orders wait. Read on demand at each
 * read, cached briefly; any failure means "no order book line", never a failed read.
 */
@Service
@Order(10)
public class OrderBookService implements MarketInput {

  private static final Logger log = LoggerFactory.getLogger(OrderBookService.class);

  private final ContextHttp http;
  private final OrderBookSettings settings;
  private final JsonMapper json;
  private final Map<String, Cached> cache = new ConcurrentHashMap<>();

  /**
   * @param http feed access
   * @param settings host, bands and wall rules
   * @param json JSON reader
   */
  public OrderBookService(ContextHttp http, OrderBookSettings settings, JsonMapper json) {
    this.http = http;
    this.settings = settings;
    this.json = json;
  }

  /** {@inheritDoc} */
  @Override
  public String name() {
    return "order book";
  }

  /** {@inheritDoc} */
  @Override
  public List<String> lines(String symbol, Instant now) {
    return liquidity(symbol, now).map(Liquidity::lines).orElse(List.of());
  }

  /**
   * The liquidity of one instrument, from the cache when fresh.
   *
   * @param symbol instrument symbol
   * @param now the time asked
   * @return the liquidity, or empty when off or unreadable
   */
  public Optional<Liquidity> liquidity(String symbol, Instant now) {
    if (!settings.enabled()) {
      return Optional.empty();
    }
    Cached cached = cache.get(symbol);
    if (cached != null && cached.at().plus(settings.cacheFor()).isAfter(now)) {
      return Optional.of(cached.liquidity());
    }
    String url =
        "%s/v2/l2orderbook/%s?depth=%d"
            .formatted(
                settings.baseUrl(),
                URLEncoder.encode(symbol, StandardCharsets.UTF_8),
                settings.depth());
    try {
      Liquidity liquidity = parse(symbol, http.get(url, Map.of()));
      cache.put(symbol, new Cached(liquidity, now));
      log.debug("Order book of {} read: {}", symbol, liquidity.lines().get(0));
      return Optional.of(liquidity);
    } catch (FeedException | IllegalArgumentException e) {
      log.warn("Order book of {} unavailable: {}", symbol, e.getMessage());
      return Optional.empty();
    }
  }

  /**
   * Parses Delta's answer: {@code {"result":{"buy":[{"price":"3704.43","size":3245}],
   * "sell":[...]}}}.
   *
   * @param symbol instrument
   * @param body response body
   * @return the liquidity
   * @throws IllegalArgumentException when a side is missing or empty
   */
  Liquidity parse(String symbol, byte[] body) {
    JsonNode result = json.readTree(body).path("result");
    return Liquidity.of(symbol, levels(result.path("buy")), levels(result.path("sell")), settings);
  }

  /** Reads one side; unreadable levels are skipped. */
  private static List<Liquidity.Level> levels(JsonNode side) {
    List<Liquidity.Level> levels = new ArrayList<>();
    for (JsonNode n : side) {
      try {
        levels.add(
            new Liquidity.Level(
                new BigDecimal(n.path("price").asString()),
                new BigDecimal(n.path("size").asString())));
      } catch (NumberFormatException e) {
        log.debug("Order book level skipped: {}", n);
      }
    }
    return levels;
  }

  /** One cached read. */
  private record Cached(Liquidity liquidity, Instant at) {}
}
