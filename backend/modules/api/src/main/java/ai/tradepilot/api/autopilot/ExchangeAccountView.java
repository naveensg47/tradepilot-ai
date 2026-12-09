package ai.tradepilot.api.autopilot;

import ai.tradepilot.api.market.Decimals;
import ai.tradepilot.common.domain.ExchangeOrder;
import ai.tradepilot.common.domain.Position;
import java.time.Instant;
import java.util.List;

/**
 * What the exchange shows right now (Positions and Orders page), read live, never from the app's
 * own records, so the user can compare the two.
 *
 * @param fetchedAt when it was read
 * @param testnet {@code true} on a test exchange
 * @param asset wallet asset
 * @param balance wallet balance, null when it could not be read
 * @param positions open positions
 * @param orders open orders, including untriggered stop-loss and take-profit legs
 * @param error why the exchange could not be read, in plain words; null when it could
 */
public record ExchangeAccountView(
    Instant fetchedAt,
    boolean testnet,
    String asset,
    String balance,
    List<PositionRow> positions,
    List<OrderRow> orders,
    String error) {

  /**
   * One open position.
   *
   * @param symbol instrument
   * @param side LONG or SHORT
   * @param contracts contracts held
   * @param entryPrice average entry
   */
  public record PositionRow(String symbol, String side, long contracts, String entryPrice) {

    /** Converts an exchange position. */
    static PositionRow from(Position p) {
      return new PositionRow(
          p.symbol(),
          p.size() > 0 ? "LONG" : "SHORT",
          Math.abs(p.size()),
          Decimals.text(p.entryPrice()));
    }
  }

  /**
   * One open order.
   *
   * @param id exchange order id
   * @param symbol instrument
   * @param side BUY or SELL
   * @param kind ENTRY, STOP_LOSS, TAKE_PROFIT or OTHER
   * @param contracts contracts not yet filled
   * @param price limit price, null for stop legs
   * @param state OPEN or PENDING (waiting for its trigger)
   * @param fromApp {@code true} when the app placed it (its client order id is one of ours)
   */
  public record OrderRow(
      long id,
      String symbol,
      String side,
      String kind,
      long contracts,
      String price,
      String state,
      boolean fromApp) {

    /** Converts an exchange order. */
    static OrderRow from(ExchangeOrder o) {
      String kind =
          o.stopKind() == null ? (o.reduceOnly() ? "OTHER" : "ENTRY") : o.stopKind().name();
      String cid = o.clientOrderId();
      return new OrderRow(
          o.exchangeOrderId(),
          o.symbol(),
          o.side().name(),
          kind,
          o.unfilledSize(),
          Decimals.text(o.limitPrice()),
          o.state().name(),
          cid != null && (cid.startsWith("tp-") || cid.startsWith("kill")));
    }
  }
}
