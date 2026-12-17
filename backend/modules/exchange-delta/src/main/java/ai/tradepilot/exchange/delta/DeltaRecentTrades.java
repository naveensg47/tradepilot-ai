package ai.tradepilot.exchange.delta;

import ai.tradepilot.common.domain.TakerTrade;
import ai.tradepilot.common.exchange.RecentTradesSource;
import ai.tradepilot.exchange.delta.dto.DeltaPublicTradeDto;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

/**
 * {@link RecentTradesSource} over Delta's public {@code /v2/trades/{symbol}} on the history host
 * (the real market by default, ADR-0079). Unsigned, read-only: nothing is ever traded through this
 * client. Each call returns Delta's newest 50 or so trades, with {@code buyer_role} telling whether
 * the buyer was the taker.
 */
@Component
public class DeltaRecentTrades implements RecentTradesSource {

  private static final Logger log = LoggerFactory.getLogger(DeltaRecentTrades.class);
  private static final Pattern SYMBOL_PATTERN = Pattern.compile("[A-Z0-9_]{2,30}");
  private static final String TAKER = "taker";

  private final DeltaRestClient client;

  /**
   * Spring constructor: an unsigned client for the history host, with its own rate limiter.
   *
   * @param properties history source settings (host, timeouts)
   * @param jsonMapper application JSON mapper
   * @param clock application clock (required by the signer, unused for unsigned calls)
   */
  @Autowired
  public DeltaRecentTrades(DeltaHistoryProperties properties, JsonMapper jsonMapper, Clock clock) {
    this(DeltaHistoricalCandleSource.clientFor(properties, jsonMapper, clock));
    log.info("Delta public trades source: {} (public, no key)", properties.baseUrl());
  }

  /**
   * Test constructor.
   *
   * @param client a client already pointed at the host
   */
  DeltaRecentTrades(DeltaRestClient client) {
    this.client = client;
  }

  /** {@inheritDoc} */
  @Override
  public List<TakerTrade> recent(String symbol) {
    if (symbol == null || !SYMBOL_PATTERN.matcher(symbol).matches()) {
      throw new IllegalArgumentException("Invalid instrument symbol: " + symbol);
    }
    List<DeltaPublicTradeDto> page =
        client.get(
            "/v2/trades/" + symbol, Map.of(), false, client.listOf(DeltaPublicTradeDto.class));
    List<TakerTrade> trades = new ArrayList<>();
    for (DeltaPublicTradeDto dto : page == null ? List.<DeltaPublicTradeDto>of() : page) {
      toTrade(symbol, dto).ifPresent(trades::add);
    }
    return trades;
  }

  /** Maps one trade; a trade without a price, size, time or taker side is skipped. */
  static Optional<TakerTrade> toTrade(String symbol, DeltaPublicTradeDto dto) {
    if (dto.price() == null
        || dto.size() == null
        || dto.size().signum() <= 0
        || dto.timestamp() == null) {
      return Optional.empty();
    }
    TakerTrade.Side side;
    if (TAKER.equals(dto.buyerRole())) {
      side = TakerTrade.Side.BUY;
    } else if (TAKER.equals(dto.sellerRole())) {
      side = TakerTrade.Side.SELL;
    } else {
      return Optional.empty();
    }
    long micros = dto.timestamp();
    Instant at = Instant.ofEpochSecond(micros / 1_000_000L, (micros % 1_000_000L) * 1_000L);
    return Optional.of(new TakerTrade(symbol, dto.price(), dto.size(), side, at));
  }
}
