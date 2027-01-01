package ai.tradepilot.indexes;

import ai.tradepilot.context.http.ContextHttp;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * How the sectors and the largest shares move today (ADR-0199). It tells whether a move of Nifty is
 * carried by many or by a few. For the trader to look at; no trade rule reads it.
 *
 * <p>The feed is asked only when somebody looks and the last answer is too old, so an app left open
 * overnight makes no calls. When a call fails the last answer stays, with its own time.
 */
@Service
public class IndexBreadth {

  private static final Logger log = LoggerFactory.getLogger(IndexBreadth.class);

  /** The client name Yahoo answers, see {@link YahooIndexPrices}. */
  private static final String AGENT = "Mozilla/5.0";

  private final ContextHttp http;
  private final BreadthSettings settings;
  private final JsonMapper json;
  private final Clock clock;

  private Breadth last = new Breadth(null, List.of(), List.of());
  private Instant askAgainAt = Instant.MIN;

  /**
   * @param http feed access
   * @param settings the members shown
   * @param json JSON reader
   * @param clock current time
   */
  public IndexBreadth(ContextHttp http, BreadthSettings settings, JsonMapper json, Clock clock) {
    this.http = http;
    this.settings = settings;
    this.json = json;
    this.clock = clock;
  }

  /**
   * The newest known moves.
   *
   * @return the moves; empty lists before the first successful read
   */
  public synchronized Breadth current() {
    Instant now = clock.instant();
    if (now.isBefore(askAgainAt)) {
      return last;
    }
    askAgainAt = now.plus(settings.maxAge());
    try {
      last = parse(http.getAs(url(), AGENT));
    } catch (RuntimeException e) {
      log.warn("Sector and share moves unavailable, keeping the last ones: {}", e.getMessage());
    }
    return last;
  }

  /** The feed's address with every symbol. */
  private String url() {
    String symbols =
        Stream.concat(settings.sectors().stream(), settings.shares().stream())
            .map(m -> URLEncoder.encode(m.feedSymbol(), StandardCharsets.UTF_8))
            .collect(Collectors.joining(","));
    return settings.urlTemplate().replace("{symbols}", symbols);
  }

  /**
   * Reads the answer. Members without a price are left out.
   *
   * @param body response body
   * @return the moves
   * @throws IllegalArgumentException when the answer holds no price at all
   */
  Breadth parse(byte[] body) {
    JsonNode root = json.readTree(body);
    List<Move> sectors = moves(root, settings.sectors());
    List<Move> shares = moves(root, settings.shares());
    Instant newest =
        Stream.concat(sectors.stream(), shares.stream())
            .map(Move::at)
            .max(Instant::compareTo)
            .orElseThrow(() -> new IllegalArgumentException("the price feed returned no moves"));
    return new Breadth(newest, sectors, shares);
  }

  /** The moves of some members, in the order of the settings. */
  private static List<Move> moves(JsonNode root, List<BreadthSettings.Member> members) {
    return members.stream()
        .flatMap(m -> move(m.name(), root.path(m.feedSymbol())).stream())
        .toList();
  }

  /**
   * One member's move since the previous close. The feed's "previousClose" is a day too old for
   * sector indexes (seen on 2027-01-01), so its full-day change is used.
   */
  private static Optional<Move> move(String name, JsonNode node) {
    JsonNode price = node.path("fulldayPrice");
    JsonNode change = node.path("fulldayChangePercent");
    JsonNode times = node.path("timestamp");
    if (!price.isNumber() || !change.isNumber() || times.isEmpty()) {
      return Optional.empty();
    }
    return Optional.of(
        new Move(
            name,
            price.decimalValue().setScale(2, RoundingMode.HALF_UP),
            change.decimalValue().setScale(2, RoundingMode.HALF_UP),
            Instant.ofEpochSecond(times.get(times.size() - 1).asLong())));
  }

  /**
   * The moves of the day.
   *
   * @param at time of the newest price; {@code null} before the first read
   * @param sectors sector indexes
   * @param shares large shares
   */
  public record Breadth(Instant at, List<Move> sectors, List<Move> shares) {}

  /**
   * One move since the previous close.
   *
   * @param name shown name
   * @param last newest price
   * @param changePct change in percent
   * @param at time of the price
   */
  public record Move(String name, BigDecimal last, BigDecimal changePct, Instant at) {}
}
