package ai.tradepilot.exchange.delta;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.DerivativesStats;
import ai.tradepilot.common.domain.ExchangeOrder;
import ai.tradepilot.common.domain.Instrument;
import ai.tradepilot.common.domain.OrderFill;
import ai.tradepilot.common.domain.OrderRequest;
import ai.tradepilot.common.domain.OrderSide;
import ai.tradepilot.common.domain.OrderState;
import ai.tradepilot.common.domain.OrderType;
import ai.tradepilot.common.domain.Position;
import ai.tradepilot.common.domain.StopKind;
import ai.tradepilot.common.domain.Ticker;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.exchange.delta.dto.DeltaCandleDto;
import ai.tradepilot.exchange.delta.dto.DeltaFillDto;
import ai.tradepilot.exchange.delta.dto.DeltaOrderDto;
import ai.tradepilot.exchange.delta.dto.DeltaPlaceOrderBody;
import ai.tradepilot.exchange.delta.dto.DeltaPositionDto;
import ai.tradepilot.exchange.delta.dto.DeltaProductDto;
import ai.tradepilot.exchange.delta.dto.DeltaTickerDto;
import ai.tradepilot.exchange.delta.dto.DeltaWalletDto;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Locale;

/** Converts between Delta wire records and domain types. Stateless; all methods are static. */
final class DeltaMapper {

  private static final long MICROS_THRESHOLD = 1_000_000_000_000_000L;
  private static final long MILLIS_THRESHOLD = 1_000_000_000_000L;

  private DeltaMapper() {}

  /** Maps a product to an instrument; tradable only if live and operational. */
  static Instrument toInstrument(DeltaProductDto dto) {
    boolean tradable =
        "live".equalsIgnoreCase(dto.state())
            && (dto.tradingStatus() == null || "operational".equalsIgnoreCase(dto.tradingStatus()));
    return new Instrument(
        dto.id(), dto.symbol(), dto.contractType(), dto.tickSize(), dto.contractValue(), tradable);
  }

  /** Maps a ticker; missing quotes map to {@code null} prices. */
  static Ticker toTicker(DeltaTickerDto dto) {
    BigDecimal bid = dto.quotes() == null ? null : dto.quotes().bestBid();
    BigDecimal ask = dto.quotes() == null ? null : dto.quotes().bestAsk();
    return new Ticker(
        dto.symbol(),
        dto.close(),
        dto.markPrice(),
        bid,
        ask,
        dto.volume(),
        parseTimestamp(dto.timestamp()));
  }

  /** Maps the derivatives fields of a ticker; Delta omits them for some products. */
  static DerivativesStats toDerivativesStats(DeltaTickerDto dto) {
    return new DerivativesStats(
        dto.symbol(),
        dto.fundingRate(),
        dto.oiContracts(),
        dto.oiValueUsd(),
        dto.oiChangeUsd6h(),
        dto.markPrice(),
        parseTimestamp(dto.timestamp()));
  }

  /** Maps a candle; Delta reports open time in Unix seconds. */
  static Candle toCandle(String symbol, Timeframe timeframe, DeltaCandleDto dto) {
    return new Candle(
        symbol,
        timeframe,
        Instant.ofEpochSecond(dto.time()),
        dto.open(),
        dto.high(),
        dto.low(),
        dto.close(),
        dto.volume() == null ? BigDecimal.ZERO : dto.volume());
  }

  /**
   * Maps an order. Unknown enum values become {@code UNKNOWN} rather than failing, and a size that
   * Delta leaves out becomes zero: callers treat zero where it cannot be right as "not told".
   */
  static ExchangeOrder toOrder(DeltaOrderDto dto) {
    long size = dto.size() == null ? 0 : dto.size();
    long unfilled = dto.unfilledSize() == null ? 0 : dto.unfilledSize();
    return new ExchangeOrder(
        dto.id(),
        dto.clientOrderId(),
        dto.productSymbol(),
        "sell".equalsIgnoreCase(dto.side()) ? OrderSide.SELL : OrderSide.BUY,
        "market_order".equalsIgnoreCase(dto.orderType()) ? OrderType.MARKET : OrderType.LIMIT,
        size,
        unfilled,
        dto.limitPrice(),
        toOrderState(dto.state(), unfilled),
        parseTimestamp(dto.createdAt()),
        dto.averageFillPrice(),
        dto.paidCommission(),
        Boolean.TRUE.equals(dto.reduceOnly()),
        toStopKind(dto.stopOrderType()));
  }

  /** Maps Delta's {@code stop_order_type}; {@code null} for a plain order. */
  static StopKind toStopKind(String stopOrderType) {
    if (stopOrderType == null || stopOrderType.isBlank()) {
      return null;
    }
    return switch (stopOrderType.toLowerCase(Locale.ROOT)) {
      case "stop_loss_order" -> StopKind.STOP_LOSS;
      case "take_profit_order" -> StopKind.TAKE_PROFIT;
      default -> StopKind.OTHER;
    };
  }

  /**
   * Picks the wallet balance of one asset from {@code GET /v2/wallet/balances}.
   *
   * @param rows wallet rows
   * @param asset asset symbol, for example {@code USD}
   * @return the balance, or {@code null} when the asset is not listed
   */
  static BigDecimal balanceOf(List<DeltaWalletDto> rows, String asset) {
    if (rows == null) {
      return null;
    }
    return rows.stream()
        .filter(r -> asset.equalsIgnoreCase(r.assetSymbol()))
        .map(DeltaWalletDto::balance)
        .findFirst()
        .orElse(null);
  }

  /** Maps a position row; Delta signs the size (negative for short). */
  static Position toPosition(DeltaPositionDto dto) {
    return new Position(dto.productSymbol(), dto.size(), dto.entryPrice());
  }

  /**
   * Builds the place-order body.
   *
   * @param request validated domain request
   * @param instrument resolved instrument (for the product id)
   * @param stopTriggerMethod bracket trigger price source
   * @return wire body
   */
  static DeltaPlaceOrderBody toPlaceOrderBody(
      OrderRequest request, Instrument instrument, String stopTriggerMethod) {
    boolean limit = request.type() == OrderType.LIMIT;
    return new DeltaPlaceOrderBody(
        instrument.exchangeId(),
        instrument.symbol(),
        request.size(),
        request.side().name().toLowerCase(Locale.ROOT),
        limit ? "limit_order" : "market_order",
        limit ? request.limitPrice().toPlainString() : null,
        request.clientOrderId(),
        limit ? "gtc" : null,
        request.reduceOnly() ? Boolean.TRUE : null,
        plain(request.stopLossPrice()),
        plain(request.takeProfitPrice()),
        request.hasBracket() ? stopTriggerMethod : null,
        null,
        null,
        null);
  }

  /**
   * Builds the body of a stop-loss placed on its own (ADR-0155): a reduce-only market order that
   * waits for its trigger price.
   *
   * @param instrument resolved instrument (for the product id)
   * @param side side that closes the position
   * @param size contracts to close
   * @param stopPrice trigger price
   * @param clientOrderId idempotency key
   * @param stopTriggerMethod trigger price source, the same as for brackets
   * @return wire body
   */
  static DeltaPlaceOrderBody toStopLossBody(
      Instrument instrument,
      OrderSide side,
      long size,
      BigDecimal stopPrice,
      String clientOrderId,
      String stopTriggerMethod) {
    return new DeltaPlaceOrderBody(
        instrument.exchangeId(),
        instrument.symbol(),
        size,
        side.name().toLowerCase(Locale.ROOT),
        "market_order",
        null,
        clientOrderId,
        null,
        Boolean.TRUE,
        null,
        null,
        null,
        "stop_loss_order",
        plain(stopPrice.stripTrailingZeros()),
        stopTriggerMethod);
  }

  /**
   * Maps a fill.
   *
   * @param dto Delta's fill
   * @return the fill
   */
  static OrderFill toFill(DeltaFillDto dto) {
    return new OrderFill(
        Long.parseLong(dto.orderId()),
        dto.productSymbol(),
        "sell".equalsIgnoreCase(dto.side()) ? OrderSide.SELL : OrderSide.BUY,
        dto.size(),
        dto.price(),
        parseTimestamp(dto.createdAt()));
  }

  /** Delta "closed" means fully filled unless contracts remain unfilled. */
  private static OrderState toOrderState(String state, long unfilled) {
    if (state == null) {
      return OrderState.UNKNOWN;
    }
    return switch (state.toLowerCase(Locale.ROOT)) {
      case "open" -> OrderState.OPEN;
      case "pending" -> OrderState.PENDING;
      case "cancelled" -> OrderState.CANCELLED;
      case "closed" -> unfilled == 0 ? OrderState.FILLED : OrderState.CANCELLED;
      default -> OrderState.UNKNOWN;
    };
  }

  /**
   * Parses Delta timestamps, which appear as seconds, milliseconds, microseconds or ISO-8601
   * depending on the endpoint.
   *
   * @param raw raw value, may be {@code null}
   * @return the instant, or {@code null} if absent or unparseable
   */
  static Instant parseTimestamp(String raw) {
    if (raw == null || raw.isBlank()) {
      return null;
    }
    try {
      long value = Long.parseLong(raw.trim());
      if (value >= MICROS_THRESHOLD) {
        return Instant.ofEpochSecond(value / 1_000_000, (value % 1_000_000) * 1_000);
      }
      return value >= MILLIS_THRESHOLD ? Instant.ofEpochMilli(value) : Instant.ofEpochSecond(value);
    } catch (NumberFormatException notNumeric) {
      try {
        return Instant.parse(raw.trim());
      } catch (DateTimeParseException e) {
        return null;
      }
    }
  }

  /** Formats a price for the wire, or {@code null}. */
  private static String plain(BigDecimal value) {
    return value == null ? null : value.toPlainString();
  }
}
