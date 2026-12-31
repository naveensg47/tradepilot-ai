package ai.tradepilot.exchange.delta;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.ExchangeOrder;
import ai.tradepilot.common.domain.Instrument;
import ai.tradepilot.common.domain.OrderFill;
import ai.tradepilot.common.domain.OrderRequest;
import ai.tradepilot.common.domain.OrderSide;
import ai.tradepilot.common.domain.Position;
import ai.tradepilot.common.domain.Ticker;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.exchange.ExchangeException;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.common.exchange.ExchangeRejectedException;
import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.exchange.delta.dto.DeltaCancelOrderBody;
import ai.tradepilot.exchange.delta.dto.DeltaCandleDto;
import ai.tradepilot.exchange.delta.dto.DeltaEditStopBody;
import ai.tradepilot.exchange.delta.dto.DeltaFillDto;
import ai.tradepilot.exchange.delta.dto.DeltaLeverageBody;
import ai.tradepilot.exchange.delta.dto.DeltaOrderDto;
import ai.tradepilot.exchange.delta.dto.DeltaPositionDto;
import ai.tradepilot.exchange.delta.dto.DeltaProductDto;
import ai.tradepilot.exchange.delta.dto.DeltaTickerDto;
import ai.tradepilot.exchange.delta.dto.DeltaWalletDto;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * {@link ExchangeGateway} adapter for Delta Exchange India (Adapter pattern).
 *
 * <p>Market data endpoints are public; order endpoints are signed. Contract specifications are
 * cached per account and symbol because they rarely change and every order needs the product id,
 * which differs between the testnet and the real exchange.
 *
 * <p>Every call goes to the Delta account chosen in the app, the testnet or the real account
 * (ADR-0109).
 */
@Component
public class DeltaExchangeGateway implements ExchangeGateway {

  /** Venue identifier shared by the REST gateway and the WebSocket stream. */
  static final String EXCHANGE_ID = "delta-india";

  /** Delta returns at most this many candles per request. */
  static final int MAX_CANDLES_PER_REQUEST = 2000;

  private static final Logger log = LoggerFactory.getLogger(DeltaExchangeGateway.class);
  private static final Pattern SYMBOL_PATTERN = Pattern.compile("[A-Z0-9_\\-]{2,40}");
  private static final Pattern CLIENT_ID_PATTERN = Pattern.compile("[A-Za-z0-9_\\-]{1,32}");

  /**
   * Error codes of an order lookup that say nothing about the order: Delta itself had trouble, or
   * its answer could not be read.
   */
  private static final Set<String> INCONCLUSIVE_LOOKUP_CODES =
      Set.of(
          "unavailable",
          "service_unavailable",
          "internal_error",
          "internal_server_error",
          "maintenance",
          "under_maintenance",
          "timeout",
          "request_timeout",
          "unknown",
          "empty_body",
          "non_json_body");

  /** Finished orders fetched per history call; one trade needs only a handful. */
  static final int HISTORY_PAGE_SIZE = 50;

  private final DeltaRestClient client;
  private final DeltaProperties properties;
  private final DeltaVenue venue;
  private final Map<String, Instrument> instrumentCache = new ConcurrentHashMap<>();

  /**
   * Single-account constructor for tests and smoke tests: always the host in {@code properties}.
   *
   * @param client low-level REST client
   * @param properties adapter configuration
   */
  public DeltaExchangeGateway(DeltaRestClient client, DeltaProperties properties) {
    this(client, properties, null);
  }

  /**
   * @param client low-level REST client
   * @param properties adapter configuration
   * @param venue which account is in use, and its host (ADR-0109); null for one fixed host
   */
  @Autowired
  public DeltaExchangeGateway(
      DeltaRestClient client, DeltaProperties properties, DeltaVenue venue) {
    this.client = client;
    this.properties = properties;
    this.venue = venue;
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
    ExchangeVenue target = client.venue();
    return instrumentCache.computeIfAbsent(
        target + ":" + checked,
        key -> {
          DeltaProductDto dto =
              client.get(
                  target,
                  "/v2/products/" + checked,
                  Map.of(),
                  false,
                  client.typeOf(DeltaProductDto.class));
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

  /**
   * {@inheritDoc}
   *
   * <p>Signed {@code POST /v2/orders} with {@code stop_order_type} and {@code reduce_only}; the
   * trigger watches the same price as the brackets.
   */
  @Override
  public ExchangeOrder placeStopLoss(
      String symbol, OrderSide side, long size, BigDecimal stopPrice, String clientOrderId) {
    Instrument instrument = getInstrument(symbol);
    log.info(
        "Placing stop-loss {} {} x{} at {} (clientOrderId={})",
        side,
        instrument.symbol(),
        size,
        stopPrice,
        clientOrderId);
    DeltaOrderDto dto =
        client.post(
            "/v2/orders",
            DeltaMapper.toStopLossBody(
                instrument,
                side,
                size,
                stopPrice,
                clientOrderId,
                properties.bracketStopTriggerMethod()),
            client.typeOf(DeltaOrderDto.class));
    ExchangeOrder order = DeltaMapper.toOrder(dto);
    log.info("Stop-loss accepted: id={} state={}", order.exchangeOrderId(), order.state());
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
   * <p>Signed {@code PUT /v2/orders} with the order id, product id and new {@code stop_price}.
   */
  @Override
  public ExchangeOrder editStopPrice(String symbol, long exchangeOrderId, BigDecimal stopPrice) {
    Instrument instrument = getInstrument(symbol);
    String price = stopPrice.stripTrailingZeros().toPlainString();
    log.info("Moving stop order {} on {} to {}", exchangeOrderId, instrument.symbol(), price);
    DeltaOrderDto dto =
        client.put(
            "/v2/orders",
            new DeltaEditStopBody(exchangeOrderId, instrument.exchangeId(), price),
            client.typeOf(DeltaOrderDto.class));
    ExchangeOrder order = DeltaMapper.toOrder(dto);
    log.info("Stop order {} is now {}", order.exchangeOrderId(), order.state());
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
    List<ExchangeOrder> orders = accountRows(page).stream().map(DeltaMapper::toOrder).toList();
    log.debug("{} open order(s) on Delta", orders.size());
    return orders;
  }

  /** {@inheritDoc} Signed {@code GET /v2/positions/margined}. */
  @Override
  public List<Position> getPositions() {
    List<DeltaPositionDto> rows =
        client.get("/v2/positions/margined", Map.of(), true, client.listOf(DeltaPositionDto.class));
    List<Position> positions = accountRows(rows).stream().map(DeltaMapper::toPosition).toList();
    log.debug("{} position row(s) on Delta", positions.size());
    return positions;
  }

  /**
   * {@inheritDoc}
   *
   * <p>Signed {@code GET /v2/orders/client_order_id/{id}}. Delta answers an unknown id with an
   * error, but its docs do not name the code. Only an answer that says the service itself had
   * trouble proves nothing about the order: that one is thrown, so the caller asks again. Any other
   * refusal counts as unknown, as does a success without an order; a code this app has not seen
   * must never keep a missing stop-loss from being put back.
   */
  @Override
  public Optional<ExchangeOrder> findOrder(String clientOrderId) {
    if (clientOrderId == null || !CLIENT_ID_PATTERN.matcher(clientOrderId).matches()) {
      throw new IllegalArgumentException("Invalid client order id: " + clientOrderId);
    }
    try {
      DeltaOrderDto dto =
          client.get(
              "/v2/orders/client_order_id/" + clientOrderId,
              Map.of(),
              true,
              client.typeOf(DeltaOrderDto.class));
      return Optional.ofNullable(dto).map(DeltaMapper::toOrder);
    } catch (ExchangeRejectedException e) {
      if (INCONCLUSIVE_LOOKUP_CODES.contains(e.errorCode())) {
        throw e;
      }
      log.info("Delta does not know client order id {} ({})", clientOrderId, e.errorCode());
      return Optional.empty();
    }
  }

  /**
   * {@inheritDoc}
   *
   * <p>Signed {@code GET /v2/orders/history?product_ids=..&start_time=..&page_size=..}; Delta takes
   * the start time in microseconds. Only plain digits go in the query, so the signed string and the
   * sent string are identical.
   */
  @Override
  public List<ExchangeOrder> getOrderHistory(String symbol, Instant since) {
    Instrument instrument = getInstrument(symbol);
    Map<String, String> query = new LinkedHashMap<>();
    query.put("product_ids", Long.toString(instrument.exchangeId()));
    query.put("start_time", Long.toString(since.getEpochSecond() * 1_000_000L));
    query.put("page_size", Integer.toString(HISTORY_PAGE_SIZE));
    List<DeltaOrderDto> page =
        client.get("/v2/orders/history", query, true, client.listOf(DeltaOrderDto.class));
    List<ExchangeOrder> orders = accountRows(page).stream().map(DeltaMapper::toOrder).toList();
    log.debug("{} finished {} order(s) since {}", orders.size(), symbol, since);
    return orders;
  }

  /**
   * {@inheritDoc}
   *
   * <p>The same call as the open-ended history, with an {@code end_time}.
   */
  @Override
  public List<ExchangeOrder> getOrderHistory(String symbol, Instant from, Instant to) {
    return window("/v2/orders/history", symbol, from, to, DeltaOrderDto.class).stream()
        .map(DeltaMapper::toOrder)
        .toList();
  }

  /** {@inheritDoc} Signed {@code GET /v2/fills}. */
  @Override
  public List<OrderFill> getFills(String symbol, Instant from, Instant to) {
    return window("/v2/fills", symbol, from, to, DeltaFillDto.class).stream()
        .map(DeltaMapper::toFill)
        .toList();
  }

  /** Only an explicit empty array confirms the absence of positions, orders or fills. */
  private static <T> List<T> accountRows(List<T> rows) {
    if (rows == null) {
      throw new ExchangeException("Missing Delta account list", "bad_response", false, null);
    }
    return rows;
  }

  /**
   * Reads one page of an account history between two moments and refuses a full page, because rows
   * may be missing from it.
   */
  private <T> List<T> window(String path, String symbol, Instant from, Instant to, Class<T> type) {
    Map<String, String> query = new LinkedHashMap<>();
    query.put("product_ids", Long.toString(getInstrument(symbol).exchangeId()));
    query.put("start_time", Long.toString(from.getEpochSecond() * 1_000_000L));
    query.put("end_time", Long.toString(to.getEpochSecond() * 1_000_000L));
    query.put("page_size", Integer.toString(HISTORY_PAGE_SIZE));
    List<T> page = client.get(path, query, true, client.listOf(type));
    List<T> rows = accountRows(page);
    log.debug("{} row(s) from {} for {} between {} and {}", rows.size(), path, symbol, from, to);
    if (rows.size() >= HISTORY_PAGE_SIZE) {
      throw new ExchangeException(
          "Delta has more rows for this time than fit on one page", TOO_MANY_ROWS, false, null);
    }
    return rows;
  }

  /** {@inheritDoc} Signed {@code GET /v2/wallet/balances}, picking the asset's row. */
  @Override
  public BigDecimal getBalance(String asset) {
    return getBalance(client.venue(), asset);
  }

  /**
   * {@inheritDoc}
   *
   * <p>Signed with that account's own key, on that account's host.
   */
  @Override
  public BigDecimal getBalance(ExchangeVenue target, String asset) {
    List<DeltaWalletDto> rows =
        client.get(
            target, "/v2/wallet/balances", Map.of(), true, client.listOf(DeltaWalletDto.class));
    BigDecimal balance = DeltaMapper.balanceOf(rows, asset);
    if (balance == null) {
      throw new ExchangeException(
          "No " + asset + " balance in the Delta wallet", "asset_not_in_wallet", false, null);
    }
    log.debug("Delta {} {} balance: {}", target, asset, balance.toPlainString());
    return balance;
  }

  /** {@inheritDoc} Signed {@code POST /v2/products/{id}/orders/leverage}. */
  @Override
  public void setLeverage(String symbol, BigDecimal leverage) {
    Instrument instrument = getInstrument(symbol);
    client.post(
        "/v2/products/" + instrument.exchangeId() + "/orders/leverage",
        new DeltaLeverageBody(leverage.stripTrailingZeros().toPlainString()),
        client.typeOf(Object.class));
    log.info("Delta order leverage for {} set to {}x", symbol, leverage.toPlainString());
  }

  /** {@inheritDoc} */
  @Override
  public boolean tradingConfigured() {
    // The key may come from Settings and change at runtime (ADR-0057), so ask the signer.
    return client.canSign();
  }

  /** {@inheritDoc} Signs for the given account only when that account has a key. */
  @Override
  public boolean tradingConfigured(ExchangeVenue target) {
    return client.canSign(target);
  }

  /**
   * {@inheritDoc}
   *
   * <p>The account chosen in the app (ADR-0109).
   */
  @Override
  public ExchangeVenue venue() {
    return client.venue();
  }

  /**
   * {@inheritDoc} Delta's test hosts all carry "testnet" in their name. Read from the host of the
   * account in use, so a testnet setting that points at a real host still counts as real money.
   */
  @Override
  public boolean isTestnet() {
    if (venue != null) {
      return venue.isTestHost(client.venue());
    }
    String host = properties.baseUrl().getHost();
    return host != null && host.contains("testnet");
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
