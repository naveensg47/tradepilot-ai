package ai.tradepilot.exchange.delta;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.exchange.HistoricalCandleSource;
import ai.tradepilot.exchange.delta.dto.DeltaCandleDto;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@link HistoricalCandleSource} over Delta's public {@code /v2/history/candles} (Phase 3c,
 * ADR-0030). It has its own unsigned {@link DeltaRestClient} pointed at {@link
 * DeltaHistoryProperties#baseUrl()}, so research history can come from the real market while
 * trading stays on the testnet.
 *
 * <p>Delta returns at most {@value #MAX_CANDLES_PER_REQUEST} candles per call, so a range is read
 * in windows of that many candles. A window before the instrument was listed comes back empty,
 * which is how callers learn how far back history goes.
 */
@Component
public class DeltaHistoricalCandleSource implements HistoricalCandleSource {

  private static final Logger log = LoggerFactory.getLogger(DeltaHistoricalCandleSource.class);

  /** Delta's page size for candle history. */
  static final int MAX_CANDLES_PER_REQUEST = 2000;

  /**
   * An instrument, {@code FUNDING:<instrument>} for its funding-rate history (ADR-0067) or {@code
   * OI:<instrument>} for its open interest in coins or ounces (ADR-0141).
   */
  private static final Pattern SYMBOL_PATTERN = Pattern.compile("((FUNDING|OI):)?[A-Z0-9_]{2,30}");

  private final DeltaRestClient client;
  private final String name;

  /**
   * Spring constructor: builds an unsigned client for the history host.
   *
   * @param properties history source settings
   * @param jsonMapper application JSON mapper
   * @param clock application clock (unused for unsigned calls, required by the signer)
   */
  @Autowired
  public DeltaHistoricalCandleSource(
      DeltaHistoryProperties properties, JsonMapper jsonMapper, Clock clock) {
    this(clientFor(properties, jsonMapper, clock), "delta:" + properties.baseUrl().getHost());
    log.info("Delta candle history source: {} (public, no key)", properties.baseUrl());
  }

  /**
   * Test constructor.
   *
   * @param client a client already pointed at the history host
   * @param name source name stored with the candles
   */
  DeltaHistoricalCandleSource(DeltaRestClient client, String name) {
    this.client = client;
    this.name = name;
  }

  /** {@inheritDoc} */
  @Override
  public String name() {
    return name;
  }

  /** {@inheritDoc} */
  @Override
  public List<Candle> getCandles(String symbol, Timeframe timeframe, Instant from, Instant to) {
    if (symbol == null || !SYMBOL_PATTERN.matcher(symbol).matches()) {
      throw new IllegalArgumentException("Invalid instrument symbol: " + symbol);
    }
    if (!from.isBefore(to)) {
      return List.of();
    }
    Duration window = timeframe.duration().multipliedBy(MAX_CANDLES_PER_REQUEST);
    TreeMap<Instant, Candle> merged = new TreeMap<>();
    int pages = 0;
    for (Instant start = from; start.isBefore(to); start = start.plus(window)) {
      Instant end = start.plus(window).isBefore(to) ? start.plus(window) : to;
      Map<String, String> query = new LinkedHashMap<>();
      query.put("resolution", timeframe.code());
      query.put("symbol", symbol);
      query.put("start", Long.toString(start.getEpochSecond()));
      query.put("end", Long.toString(end.getEpochSecond()));
      List<DeltaCandleDto> page =
          client.get("/v2/history/candles", query, false, client.listOf(DeltaCandleDto.class));
      pages++;
      for (DeltaCandleDto dto : page == null ? List.<DeltaCandleDto>of() : page) {
        Candle candle = DeltaMapper.toCandle(symbol, timeframe, dto);
        if (!candle.openTime().isBefore(from) && candle.openTime().isBefore(to)) {
          merged.put(candle.openTime(), candle);
        }
      }
    }
    log.debug(
        "History {}: {} {} {} candle(s) in {} page(s) for [{}, {})",
        name,
        merged.size(),
        symbol,
        timeframe.code(),
        pages,
        from,
        to);
    return new ArrayList<>(merged.values());
  }

  /** Builds the unsigned client with the history host's timeouts and rate limit. */
  static DeltaRestClient clientFor(
      DeltaHistoryProperties properties, JsonMapper jsonMapper, Clock clock) {
    DeltaProperties adapter = properties.asAdapterProperties();
    return new DeltaRestClient(
        DeltaHttpPolicies.restClient(adapter),
        new DeltaSigner(adapter.credentials(), clock),
        jsonMapper,
        DeltaHttpPolicies.rateLimiter(adapter),
        DeltaHttpPolicies.retry(adapter));
  }
}
