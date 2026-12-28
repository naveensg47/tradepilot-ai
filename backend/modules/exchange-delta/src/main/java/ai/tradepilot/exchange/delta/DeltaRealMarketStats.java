package ai.tradepilot.exchange.delta;

import ai.tradepilot.common.domain.DerivativesStats;
import ai.tradepilot.common.exchange.RealMarketStatsSource;
import ai.tradepilot.exchange.delta.dto.DeltaTickerDto;
import java.time.Clock;
import java.util.Map;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@link RealMarketStatsSource} over Delta's public {@code /v2/tickers/{symbol}} on the history
 * host (the real market by default, ADR-0169). Unsigned, read-only: nothing is ever traded through
 * this client.
 */
@Component
public class DeltaRealMarketStats implements RealMarketStatsSource {

  private static final Logger log = LoggerFactory.getLogger(DeltaRealMarketStats.class);
  private static final Pattern SYMBOL_PATTERN = Pattern.compile("[A-Z0-9_]{2,30}");

  private final DeltaRestClient client;

  /**
   * Spring constructor: an unsigned client for the history host, with its own rate limiter.
   *
   * @param properties history source settings (host, timeouts)
   * @param jsonMapper application JSON mapper
   * @param clock application clock (required by the signer, unused for unsigned calls)
   */
  @Autowired
  public DeltaRealMarketStats(
      DeltaHistoryProperties properties, JsonMapper jsonMapper, Clock clock) {
    this(DeltaHistoricalCandleSource.clientFor(properties, jsonMapper, clock));
    log.info("Delta funding and open interest source: {} (public, no key)", properties.baseUrl());
  }

  /**
   * Test constructor.
   *
   * @param client a client already pointed at the host
   */
  DeltaRealMarketStats(DeltaRestClient client) {
    this.client = client;
  }

  /** {@inheritDoc} */
  @Override
  public DerivativesStats stats(String symbol) {
    if (symbol == null || !SYMBOL_PATTERN.matcher(symbol).matches()) {
      throw new IllegalArgumentException("Invalid instrument symbol: " + symbol);
    }
    DerivativesStats stats =
        DeltaMapper.toDerivativesStats(
            client.get(
                "/v2/tickers/" + symbol, Map.of(), false, client.typeOf(DeltaTickerDto.class)));
    log.debug(
        "Real-market stats {}: funding={}% oi=${} change over 6h=${}",
        symbol, stats.fundingRatePct(), stats.openInterestUsd(), stats.openInterestChangeUsd6h());
    return stats;
  }
}
