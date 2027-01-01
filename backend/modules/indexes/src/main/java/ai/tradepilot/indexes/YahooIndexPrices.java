package ai.tradepilot.indexes;

import ai.tradepilot.context.http.ContextHttp;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.TreeMap;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Daily index prices from Yahoo Finance's free chart endpoint, no key (as the macro drivers). */
@Component
public class YahooIndexPrices implements IndexPrices {

  /** Yahoo answered this general name on 2027-01-01 and refused longer ones (HTTP 429). */
  private static final String AGENT = "Mozilla/5.0";

  private final ContextHttp http;
  private final IndexSettings settings;
  private final JsonMapper json;

  /**
   * @param http feed access
   * @param settings the endpoint
   * @param json JSON reader
   */
  public YahooIndexPrices(ContextHttp http, IndexSettings settings, JsonMapper json) {
    this.http = http;
    this.settings = settings;
    this.json = json;
  }

  /** {@inheritDoc} */
  @Override
  public List<DayBar> days(String feedSymbol) {
    String url =
        settings
            .urlTemplate()
            .replace("{symbol}", URLEncoder.encode(feedSymbol, StandardCharsets.UTF_8));
    return parse(http.getAs(url, AGENT));
  }

  /**
   * Reads the answer. Days with a missing price are left out, as in the test on past prices; when a
   * day comes twice the newer entry wins.
   *
   * @param body response body
   * @return days, oldest first
   * @throws IllegalArgumentException when the answer holds no day
   */
  List<DayBar> parse(byte[] body) {
    JsonNode result = json.readTree(body).path("chart").path("result").path(0);
    JsonNode times = result.path("timestamp");
    JsonNode quote = result.path("indicators").path("quote").path(0);
    TreeMap<LocalDate, DayBar> days = new TreeMap<>();
    for (int i = 0; i < times.size(); i++) {
      BigDecimal open = price(quote, "open", i);
      BigDecimal high = price(quote, "high", i);
      BigDecimal low = price(quote, "low", i);
      BigDecimal close = price(quote, "close", i);
      if (open == null || high == null || low == null || close == null) {
        continue;
      }
      LocalDate day =
          Instant.ofEpochSecond(times.get(i).asLong()).atZone(TradingDays.INDIA).toLocalDate();
      days.put(day, new DayBar(day, open, high, low, close));
    }
    if (days.isEmpty()) {
      throw new IllegalArgumentException("the price feed returned no days");
    }
    return List.copyOf(days.values());
  }

  /** One price with two decimals, or {@code null} when it is missing or not positive. */
  private static BigDecimal price(JsonNode quote, String field, int index) {
    JsonNode value = quote.path(field).path(index);
    if (!value.isNumber() || value.decimalValue().signum() <= 0) {
      return null;
    }
    return value.decimalValue().setScale(2, RoundingMode.HALF_UP);
  }
}
