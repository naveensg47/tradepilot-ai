package ai.tradepilot.context.macro;

import ai.tradepilot.context.http.ContextHttp;
import ai.tradepilot.context.http.FeedException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Loads past hourly prices of the macro markets for tests of the AI on past markets (ADR-0141),
 * from the same free source as the live ones. Live reads never use it.
 */
@Service
public class MacroHistory {

  private static final Logger log = LoggerFactory.getLogger(MacroHistory.class);

  /** Extra days before the period, so its first day has a previous close even after holidays. */
  private static final Duration BEFORE = Duration.ofDays(7);

  private final ContextHttp http;
  private final MacroSettings settings;
  private final JsonMapper json;

  /**
   * @param http feed access
   * @param settings markets and endpoint
   * @param json JSON reader
   */
  public MacroHistory(ContextHttp http, MacroSettings settings, JsonMapper json) {
    this.http = http;
    this.settings = settings;
    this.json = json;
  }

  /**
   * Loads every market.
   *
   * @param from start of the period
   * @param to end of the period
   * @return the past prices
   * @throws FeedException when a market could not be loaded; a test must not mix reads with and
   *     without it
   */
  public PastMacro load(Instant from, Instant to) {
    List<PastMacro.Series> all = new ArrayList<>();
    for (MacroSettings.Market market : settings.markets()) {
      String url =
          settings
              .historyUrlTemplate()
              .replace("{symbol}", URLEncoder.encode(market.symbol(), StandardCharsets.UTF_8))
              .replace("{from}", Long.toString(from.minus(BEFORE).getEpochSecond()))
              .replace("{to}", Long.toString(to.getEpochSecond()));
      PastMacro.Series series =
          parse(market, http.get(url, Map.of("User-Agent", MacroService.BROWSER_AGENT)));
      log.info("Past prices of {}: {} hours", market.name(), series.bars().size());
      all.add(series);
    }
    return new PastMacro(all, Duration.ofMinutes(settings.staleAfterMinutes()));
  }

  /** Reads the chart answer described at {@link MacroService#parse}. */
  private PastMacro.Series parse(MacroSettings.Market market, byte[] body) {
    JsonNode result = json.readTree(body).path("chart").path("result").path(0);
    JsonNode times = result.path("timestamp");
    JsonNode closes = result.path("indicators").path("quote").path(0).path("close");
    List<PastMacro.Bar> bars = new ArrayList<>();
    for (int i = 0; i < times.size() && i < closes.size(); i++) {
      if (closes.get(i).isNumber()) {
        Instant start = Instant.ofEpochSecond(times.get(i).asLong());
        bars.add(new PastMacro.Bar(start.plus(Duration.ofHours(1)), closes.get(i).decimalValue()));
      }
    }
    if (bars.isEmpty()) {
      throw new FeedException("No past prices for " + market.name());
    }
    return new PastMacro.Series(market, zone(result.path("meta")), bars);
  }

  /** The exchange's time zone, or UTC when it is missing. */
  private static ZoneId zone(JsonNode meta) {
    try {
      return ZoneId.of(meta.path("exchangeTimezoneName").asString("UTC"));
    } catch (DateTimeException e) {
      return ZoneOffset.UTC;
    }
  }
}
