package ai.tradepilot.context.sentiment;

import ai.tradepilot.common.domain.FearGreed;
import ai.tradepilot.common.schedule.SlowJobs;
import ai.tradepilot.context.http.ContextHttp;
import ai.tradepilot.context.http.FeedException;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Keeps the latest crypto Fear and Greed Index from alternative.me (free, no key; attribution is
 * shown next to the value in the UI, as their terms ask). The index changes once a day, so it is
 * read every hour on a schedule and never while a decision waits.
 */
@Service
public class FearGreedService {

  private static final Logger log = LoggerFactory.getLogger(FearGreedService.class);

  private final ContextHttp http;
  private final FearGreedSettings settings;
  private final JsonMapper json;
  private final AtomicReference<FearGreed> latest = new AtomicReference<>();

  /**
   * @param http feed access
   * @param settings endpoint and instruments
   * @param json JSON reader
   */
  public FearGreedService(ContextHttp http, FearGreedSettings settings, JsonMapper json) {
    this.http = http;
    this.settings = settings;
    this.json = json;
  }

  /** Reads the index again; hourly, first shortly after startup. */
  @Scheduled(
      scheduler = SlowJobs.SCHEDULER,
      initialDelayString = "${tradepilot.context.fear-greed.initial-delay:25s}",
      fixedDelayString = "${tradepilot.context.fear-greed.refresh-every:1h}")
  public void refresh() {
    if (!settings.enabled()) {
      return;
    }
    try {
      FearGreed value = parse(http.get(settings.url(), Map.of()));
      latest.set(value);
      log.info("Fear and Greed Index: {} ({})", value.value(), value.label());
    } catch (FeedException | IllegalArgumentException e) {
      log.warn("Fear and Greed Index unavailable, keeping the last value: {}", e.getMessage());
    }
  }

  /**
   * The index for an instrument it applies to.
   *
   * @param symbol instrument symbol
   * @return the latest value, or empty for other instruments or before the first read
   */
  public Optional<FearGreed> forSymbol(String symbol) {
    if (!settings.symbols().contains(symbol)) {
      return Optional.empty();
    }
    return Optional.ofNullable(latest.get());
  }

  /**
   * Parses alternative.me's answer: {@code {"data":[{"value":"25","value_classification":"Extreme
   * Fear","timestamp":"1765238400"}]}}.
   *
   * @param body response body
   * @return the newest value
   * @throws IllegalArgumentException when the answer has no usable value
   */
  FearGreed parse(byte[] body) {
    JsonNode first = json.readTree(body).path("data").path(0);
    if (first.isMissingNode()) {
      throw new IllegalArgumentException("no data in the answer");
    }
    try {
      int value = Integer.parseInt(first.path("value").asString());
      long seconds = Long.parseLong(first.path("timestamp").asString());
      return new FearGreed(
          value, first.path("value_classification").asString(), Instant.ofEpochSecond(seconds));
    } catch (NumberFormatException e) {
      throw new IllegalArgumentException("unreadable value: " + e.getMessage(), e);
    }
  }
}
