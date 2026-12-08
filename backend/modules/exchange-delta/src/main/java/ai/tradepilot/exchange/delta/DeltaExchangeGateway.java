package ai.tradepilot.exchange.delta;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.DerivativesStats;
import ai.tradepilot.common.domain.ExchangeOrder;
import ai.tradepilot.common.domain.Instrument;
import ai.tradepilot.common.domain.OrderRequest;
import ai.tradepilot.common.domain.Position;
import ai.tradepilot.common.domain.Ticker;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.common.exchange.ExchangeRejectedException;
import ai.tradepilot.exchange.delta.dto.DeltaCancelOrderBody;
import ai.tradepilot.exchange.delta.dto.DeltaCandleDto;
import ai.tradepilot.exchange.delta.dto.DeltaOrderDto;
import ai.tradepilot.exchange.delta.dto.DeltaPositionDto;
import ai.tradepilot.exchange.delta.dto.DeltaProductDto;
import ai.tradepilot.exchange.delta.dto.DeltaTickerDto;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * {@link ExchangeGateway} adapter for Delta Exchange India (Adapter pattern).
 *
 * <p>Market data endpoints are public; order endpoints are signed. Contract specifications are
 * cached per symbol because they rarely change and every order needs the product id.
 */
@Component
public class DeltaExchangeGateway implements ExchangeGateway {

  /** Venue identifier shared by the REST gateway and the WebSocket stream. */
  static final String EXCHANGE_ID = "delta-india";

  /** Delta returns at most this many candles per request. */
  static final int MAX_CANDLES_PER_REQUEST = 2000;

  private static final Logger log = LoggerFactory.getLogger(DeltaExchangeGateway.class);
  private static final Pattern SYMBOL_PATTERN = Pattern.compile("[A-Z0-9_\\-]{2,40}");

  private final DeltaRestClient client;
  private final DeltaProperties properties;
  private final Map<String, Instrument> instrumentCache = new ConcurrentHashMap<>();

  /**
   * @param client low-level REST client
   * @param properties adapter configuration
   */
  public DeltaExchangeGateway(DeltaRestClient client, DeltaProperties properties) {
    this.client = client;
    this.properties = properties;
  }

  /** {@inheritDoc} */
  @Override
  public String exchangeId() {
    return EXCHANGE_ID;
  }

  /** {@inheritDoc} Results are cached for the lifetime of the process. */
  @Override
  public Instrument getInstrument(String symbol) {
    String checked = requireValidSymbol(symbol);
    return instrumentCache.computeIfAbsent(
        checked,
        key -> {
          DeltaProductDto dto =
              client.get(
                  "/v2/products/" + key, Map.of(), false, client.typeOf(DeltaProductDto.class));
          Instrument instrument = DeltaMapper.toInstrument(dto);
          log.info(
              "Loaded instrument {} (id={}, tick={}, tradable={})",
              instrument.symbol(),
              instrument.exchangeId(),
              instrument.tickSize(),
              instrument.tradable());
          return instrument;
        });
  }

  /** {@inheritDoc} */
  @Override
  public Ticker getTicker(String symbol) {
    String checked = requireValidSymbol(symbol);
    DeltaTickerDto dto =
        client.get("/v2/tickers/" + checked, Map.of(), false, client.typeOf(DeltaTickerDto.class));
    return DeltaMapper.toTicker(dto);
  }

  /**
   * {@inheritDoc}
   *
   * <p>Delta reports funding and open interest on the same public ticker as prices, so this is one
   * unsigned call.
   */
  @Override
  public DerivativesStats getDerivativesStats(String symbol) {
    String checked = requireValidSymbol(symbol);
    DeltaTickerDto dto =
        client.get("/v2/tickers/" + checked, Map.of(), false, client.typeOf(DeltaTickerDto.class));
    DerivativesStats stats = DeltaMapper.toDerivativesStats(dto);
    log.debug(
        "Derivatives stats {}: funding={}% oi={} contracts (${})",
        checked, stats.fundingRatePct(), stats.openInterestContracts(), stats.openInterestUsd());
    return stats;
  }

  /**
   * {@inheritDoc}
   *
   * <p>Splits the range into windows of {@value #MAX_CANDLES_PER_REQUEST} candles, merges the pages
   * by open time (Delta's ordering is not documented) and drops anything outside the range.
   */
  @Override
  public List<Candle> getCandles(String symbol, Timeframe timeframe, Instant from, Instant to) {
    String checked = requireValidSymbol(symbol);
    Objects.requireNonNull(timeframe, "timeframe");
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
      query.put("symbol", checked);
      query.put("start", Long.toString(start.getEpochSecond()));
      query.put("end", Long.toString(end.getEpochSecond()));
      List<DeltaCandleDto> page =
          client.get("/v2/history/candles", query, false, client.listOf(DeltaCandleDto.class));
      pages++;
      for (DeltaCandleDto dto : page == null ? List.<DeltaCandleDto>of() : page) {
        Candle candle = DeltaMapper.toCandle(checked, timeframe, dto);
        if (!candle.openTime().isBefore(from) && candle.openTime().isBefore(to)) {
          merged.put(candle.openTime(), candle);
        }
      }
    }
    log.debug(
        "Fetched {} {} {} candles in {} page(s) for [{}, {})",
        merged.size(),
        checked,
        timeframe.code(),
        pages,
        from,
        to);
    return new ArrayList<>(merged.values());
  }

  /** {@inheritDoc} */
  @Override
  public ExchangeOrder placeOrder(OrderRequest request) {
    Instrument instrument = getInstrument(request.symbol());
    if (!instrument.tradable()) {
      throw new ExchangeRejectedException(
          "Instrument " + instrument.symbol() + " is not tradable", "instrument_not_tradable");
    }
    log.info(
        "Placing {} {} {} x{} @ {} (clientOrderId={}, sl={}, tp={})",
        request.side(),
        request.type(),
        request.symbol(),
        request.size(),
        request.limitPrice(),
        request.clientOrderId(),
        request.stopLossPrice(),
        request.takeProfitPrice());
    DeltaOrderDto dto =
        client.post(
            "/v2/orders",
            DeltaMapper.toPlaceOrderBody(
                request, instrument, properties.bracketStopTriggerMethod()),
            client.typeOf(DeltaOrderDto.class));
    ExchangeOrder order = DeltaMapper.toOrder(dto);
    log.info(
        "Order accepted: id={} clientOrderId={} state={}",
        order.exchangeOrderId(),
        order.clientOrderId(),
        order.state());
    return order;
  }

  /** {@inheritDoc} */
  @Override
  public ExchangeOrder cancelOrder(String symbol, long exchangeOrderId) {
    Instrument instrument = getInstrument(symbol);
    log.info("Cancelling order {} on {}", exchangeOrderId, instrument.symbol());
    DeltaOrderDto dto =
        client.delete(
            "/v2/orders",
            new DeltaCancelOrderBody(exchangeOrderId, instrument.exchangeId()),
            client.typeOf(DeltaOrderDto.class));
    ExchangeOrder order = DeltaMapper.toOrder(dto);
    log.info("Order {} is now {}", order.exchangeOrderId(), order.state());
    return order;
  }

  /**
   * {@inheritDoc}
   *
   * <p>Signed {@code GET /v2/orders} without filters, which returns the active (open and pending)
   * orders. No query string is sent on purpose: the signature must cover exactly the string Delta
   * receives, and a comma-separated filter would be URL-encoded on the way.
   */
  @Override
  public List<ExchangeOrder> getOpenOrders() {
    List<DeltaOrderDto> page =
        client.get("/v2/orders", Map.of(), true, client.listOf(DeltaOrderDto.class));
    List<ExchangeOrder> orders =
        (page == null ? List.<DeltaOrderDto>of() : page)
            .stream().map(DeltaMapper::toOrder).toList();
    log.debug("{} open order(s) on Delta", orders.size());
    return orders;
  }

  /** {@inheritDoc} Signed {@code GET /v2/positions/margined}. */
  @Override
  public List<Position> getPositions() {
    List<DeltaPositionDto> rows =
        client.get("/v2/positions/margined", Map.of(), true, client.listOf(DeltaPositionDto.class));
    List<Position> positions =
        (rows == null ? List.<DeltaPositionDto>of() : rows)
            .stream().map(DeltaMapper::toPosition).toList();
    log.debug("{} position row(s) on Delta", positions.size());
    return positions;
  }

  /**
   * Validates a symbol before it is placed in a URL path, preventing path injection.
   *
   * @param symbol candidate symbol
   * @return the same symbol
   */
  private static String requireValidSymbol(String symbol) {
    if (symbol == null || !SYMBOL_PATTERN.matcher(symbol).matches()) {
      throw new IllegalArgumentException("Invalid instrument symbol: " + symbol);
    }
    return symbol;
  }
}
