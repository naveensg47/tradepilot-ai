package ai.tradepilot.common.exchange;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.DerivativesStats;
import ai.tradepilot.common.domain.ExchangeOrder;
import ai.tradepilot.common.domain.Instrument;
import ai.tradepilot.common.domain.OrderFill;
import ai.tradepilot.common.domain.OrderRequest;
import ai.tradepilot.common.domain.OrderSide;
import ai.tradepilot.common.domain.Position;
import ai.tradepilot.common.domain.Ticker;
import ai.tradepilot.common.domain.Timeframe;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * Port through which the platform talks to a trading venue (hexagonal architecture).
 *
 * <p>Business modules depend only on this interface; adapters such as the Delta Exchange client
 * implement it. A Zerodha adapter can be added later without touching callers. Implementations
 * signal failures with {@link ExchangeException} subtypes.
 */
public interface ExchangeGateway {

  /** Error code of a history read that would have returned only a part. */
  String TOO_MANY_ROWS = "too_many_rows";

  /** Returns a short identifier of the venue, for example {@code delta-india}. */
  String exchangeId();

  /**
   * Looks up the contract specification of one instrument.
   *
   * @param symbol instrument symbol
   * @return the instrument
   * @throws ExchangeException if the call fails or the symbol is unknown
   */
  Instrument getInstrument(String symbol);

  /**
   * Fetches the latest ticker for one instrument.
   *
   * @param symbol instrument symbol
   * @return the latest ticker
   */
  Ticker getTicker(String symbol);

  /**
   * Fetches funding rate and open interest for one perpetual contract (Phase 2a market context).
   *
   * @param symbol instrument symbol
   * @return the latest derivatives statistics; fields the exchange does not report are null
   */
  DerivativesStats getDerivativesStats(String symbol);

  /**
   * Fetches historical candles whose open time lies in {@code [from, to)}, oldest first.
   * Implementations page through exchange limits transparently. The last candle may still be
   * forming; callers decide whether to keep it.
   *
   * @param symbol instrument symbol
   * @param timeframe candle resolution
   * @param from inclusive start
   * @param to exclusive end
   * @return candles sorted by open time ascending, without duplicates
   */
  List<Candle> getCandles(String symbol, Timeframe timeframe, Instant from, Instant to);

  /**
   * Places an order. This call is not retried automatically: retries must go through the caller's
   * idempotency handling using the request's client order id.
   *
   * @param request validated order request
   * @return the order as accepted by the exchange
   */
  ExchangeOrder placeOrder(OrderRequest request);

  /**
   * Cancels an open order.
   *
   * @param symbol instrument symbol the order belongs to
   * @param exchangeOrderId exchange-assigned order id
   * @return the order after cancellation
   */
  ExchangeOrder cancelOrder(String symbol, long exchangeOrderId);

  /**
   * Moves the trigger price of a resting stop order, for example the stop-loss of a bracket (Phase
   * 2c trade manager: break-even and trailing stop). The order keeps its id and size.
   *
   * @param symbol instrument symbol the order belongs to
   * @param exchangeOrderId exchange-assigned id of the stop order
   * @param stopPrice new trigger price
   * @return the order after the change
   */
  ExchangeOrder editStopPrice(String symbol, long exchangeOrderId, BigDecimal stopPrice);

  /**
   * Places a stop-loss order on its own, for an open position whose stop is missing (ADR-0155). It
   * closes at market when the trigger price is reached and can only reduce the position, so it
   * never opens one. Like {@link #placeOrder}, not retried automatically.
   *
   * @param symbol instrument symbol
   * @param side side that closes the position
   * @param size contracts to close
   * @param stopPrice trigger price
   * @param clientOrderId idempotency key
   * @return the waiting stop order
   */
  ExchangeOrder placeStopLoss(
      String symbol, OrderSide side, long size, BigDecimal stopPrice, String clientOrderId);

  /**
   * Lists the account's open orders on every instrument, including untriggered stop and take-profit
   * orders (Phase 2b kill switch, Phase 2c reconciliation).
   *
   * @return open orders; empty when there are none
   */
  List<ExchangeOrder> getOpenOrders();

  /**
   * Lists the account's positions on every instrument. Flat instruments may be omitted or reported
   * with size zero.
   *
   * @return positions
   */
  List<Position> getPositions();

  /**
   * Looks up one order by the client order id it was placed with, whatever its state (Phase 2c:
   * resolves an order whose placement outcome was unknown, and detects fills).
   *
   * @param clientOrderId the idempotency key given at placement
   * @return the order, or empty when the exchange does not know it
   */
  Optional<ExchangeOrder> findOrder(String clientOrderId);

  /**
   * Lists finished orders (filled or cancelled) of one instrument created since a moment, newest
   * first (Phase 2c: finds the exit fills and fees of a closed trade).
   *
   * @param symbol instrument symbol
   * @param since lower bound on the order creation time
   * @return finished orders, at most one page
   */
  List<ExchangeOrder> getOrderHistory(String symbol, Instant since);

  /**
   * Lists all finished orders of one instrument between two moments, for checking a trade that is
   * long over (ADR-0154). Unlike {@link #getOrderHistory(String, Instant)} it never returns a part
   * of them.
   *
   * @param symbol instrument symbol
   * @param from start of the window
   * @param to end of the window
   * @return every finished order in the window
   * @throws ExchangeException with code {@link #TOO_MANY_ROWS} when they may not fit on one page
   */
  List<ExchangeOrder> getOrderHistory(String symbol, Instant from, Instant to);

  /**
   * Lists all fills of one instrument between two moments (ADR-0154).
   *
   * @param symbol instrument symbol
   * @param from start of the window
   * @param to end of the window
   * @return every fill in the window
   * @throws ExchangeException with code {@link #TOO_MANY_ROWS} when they may not fit on one page
   */
  List<OrderFill> getFills(String symbol, Instant from, Instant to);

  /**
   * Total wallet balance of one asset, including margin in use (Phase 2c: the equity that real
   * trades are sized from).
   *
   * @param asset asset symbol, for example {@code USD}
   * @return the balance
   * @throws ExchangeException when the asset is not in the wallet or the call fails
   */
  BigDecimal getBalance(String asset);

  /**
   * Sets the leverage new orders on one instrument use, so the margin a trade locks matches the
   * account's leverage cap.
   *
   * @param symbol instrument symbol
   * @param leverage leverage, for example 5
   */
  void setLeverage(String symbol, BigDecimal leverage);

  /** Returns {@code true} when an API key is configured, so signed (trading) calls can work. */
  boolean tradingConfigured();

  /** Returns {@code true} when the adapter talks to a test exchange, where money is not real. */
  boolean isTestnet();

  /**
   * Returns which Delta account the adapter trades on now (ADR-0109).
   *
   * @return the testnet or the real account
   */
  default ExchangeVenue venue() {
    return isTestnet() ? ExchangeVenue.TESTNET : ExchangeVenue.LIVE;
  }

  /**
   * Returns {@code true} when a key is set up for one account, whichever is in use now, so the app
   * can say whether a switch would be able to trade (ADR-0109).
   *
   * @param venue the testnet or the real account
   * @return whether signed calls would work there
   */
  default boolean tradingConfigured(ExchangeVenue venue) {
    return venue == venue() && tradingConfigured();
  }

  /**
   * Reads the wallet balance on one account, whichever is in use now: checks a key before it is
   * used, and shows the trader what the account they are about to switch to holds (ADR-0109).
   *
   * @param venue the testnet or the real account
   * @param asset settlement asset, for example {@code USD}
   * @return available balance
   * @throws ExchangeException when the call fails or the key is refused
   */
  default BigDecimal getBalance(ExchangeVenue venue, String asset) {
    if (venue != venue()) {
      throw new ExchangeException(
          "This exchange cannot read another account", "unsupported", false, null);
    }
    return getBalance(asset);
  }
}
