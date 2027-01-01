package ai.tradepilot.context.macro;

import ai.tradepilot.common.schedule.SlowJobs;
import ai.tradepilot.context.http.ContextHttp;
import ai.tradepilot.context.http.FeedException;
import ai.tradepilot.context.inputs.MarketInput;
import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.annotation.Order;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Keeps the latest dollar index, euro/dollar, US 10-year yield and crude oil (ADR-0047, ADR-0131),
 * read every few minutes on a schedule from Yahoo Finance's free chart endpoint (no key), never
 * while a read waits. A failed market keeps its last value; quotes older than the stale limit
 * (weekend, holiday) are left out of the read.
 */
@Service
@Order(20)
public class MacroService implements MarketInput {

  private static final Logger log = LoggerFactory.getLogger(MacroService.class);

  /** Browsers' user agent: Yahoo refuses unknown agents more often. */
  static final String BROWSER_AGENT =
      "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130 Safari/537";

  private final ContextHttp http;
  private final MacroSettings settings;
  private final JsonMapper json;
  private final Map<String, MacroQuote> latest = new ConcurrentHashMap<>();

  /**
   * @param http feed access
   * @param settings markets and endpoint
   * @param json JSON reader
   */
  public MacroService(ContextHttp http, MacroSettings settings, JsonMapper json) {
    this.http = http;
    this.settings = settings;
    this.json = json;
  }

  /** Reads every market again; every 5 minutes by default, first shortly after startup. */
  @Scheduled(
      scheduler = SlowJobs.SCHEDULER,
      initialDelayString = "${tradepilot.context.macro.initial-delay:20s}",
      fixedDelayString = "${tradepilot.context.macro.refresh-every:5m}")
  public void refresh() {
    if (!settings.enabled()) {
      return;
    }
    int read = 0;
    for (MacroSettings.Market market : settings.markets()) {
      String url =
          settings
              .urlTemplate()
              .replace("{symbol}", URLEncoder.encode(market.symbol(), StandardCharsets.UTF_8));
      try {
        MacroQuote quote = parse(market, http.get(url, Map.of("User-Agent", BROWSER_AGENT)));
        latest.put(market.symbol(), quote);
        read++;
      } catch (FeedException | IllegalArgumentException e) {
        log.warn("{} unavailable, keeping the last value: {}", market.name(), e.getMessage());
      }
    }
    log.debug("Macro drivers read: {} of {}", read, settings.markets().size());
  }

  /** {@inheritDoc} */
  @Override
  public String name() {
    return "macro drivers";
  }

  /** {@inheritDoc} */
  @Override
  public List<String> lines(String symbol, Instant now) {
    return quotes(symbol, now).stream().map(q -> q.line(now)).toList();
  }

  /**
   * The fresh quotes for an instrument's read.
   *
   * @param symbol instrument symbol
   * @param now the read time
   * @return the quotes in configured order, stale ones left out
   */
  public List<MacroQuote> quotes(String symbol, Instant now) {
    if (!settings.enabled() || !settings.appliesTo().contains(symbol)) {
      return List.of();
    }
    Instant oldest = now.minus(Duration.ofMinutes(settings.staleAfterMinutes()));
    List<MacroQuote> fresh = new ArrayList<>();
    for (MacroSettings.Market market : settings.markets()) {
      MacroQuote q = latest.get(market.symbol());
      if (q != null && q.asOf().isAfter(oldest)) {
        fresh.add(q);
      }
    }
    return fresh;
  }

  /**
   * Parses Yahoo's chart answer: {@code {"chart":{"result":[{"meta":{"regularMarketPrice":99.1,
   * "chartPreviousClose":99.4,"regularMarketTime":1765450000},"timestamp":[...],
   * "indicators":{"quote":[{"close":[...]}]}}]}}}.
   *
   * @param market the market asked for
   * @param body response body
   * @return the quote
   * @throws IllegalArgumentException when there is no usable price
   */
  MacroQuote parse(MacroSettings.Market market, byte[] body) {
    JsonNode result = json.readTree(body).path("chart").path("result").path(0);
    JsonNode meta = result.path("meta");
    if (!meta.path("regularMarketPrice").isNumber()) {
      throw new IllegalArgumentException("no price for " + market.symbol());
    }
    BigDecimal last = meta.path("regularMarketPrice").decimalValue();
    JsonNode prev =
        meta.path("previousClose").isNumber()
            ? meta.path("previousClose")
            : meta.path("chartPreviousClose");
    BigDecimal previousClose = prev.isNumber() ? prev.decimalValue() : null;
    long lastTime = meta.path("regularMarketTime").asLong(0);
    Instant asOf = Instant.ofEpochSecond(lastTime);
    return new MacroQuote(market, last, previousClose, hourAgo(result, lastTime), asOf);
  }

  /** The last close at least an hour before the last price, or {@code null}. */
  private static BigDecimal hourAgo(JsonNode result, long lastTime) {
    JsonNode times = result.path("timestamp");
    JsonNode closes = result.path("indicators").path("quote").path(0).path("close");
    BigDecimal found = null;
    for (int i = 0; i < times.size() && i < closes.size(); i++) {
      if (times.get(i).asLong() <= lastTime - 3600 && closes.get(i).isNumber()) {
        found = closes.get(i).decimalValue();
      }
    }
    return found;
  }
}
