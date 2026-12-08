package ai.tradepilot.common.exchange;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.DerivativesStats;
import ai.tradepilot.common.domain.ExchangeOrder;
import ai.tradepilot.common.domain.Instrument;
import ai.tradepilot.common.domain.OrderRequest;
import ai.tradepilot.common.domain.Position;
import ai.tradepilot.common.domain.Ticker;
import ai.tradepilot.common.domain.Timeframe;
import java.time.Instant;
import java.util.List;

/**
 * Port through which the platform talks to a trading venue (hexagonal architecture).
 *
 * <p>Business modules depend only on this interface; adapters such as the Delta Exchange client
 * implement it. A Zerodha adapter can be added later without touching callers. Implementations
 * signal failures with {@link ExchangeException} subtypes.
 */
public interface ExchangeGateway {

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
}
