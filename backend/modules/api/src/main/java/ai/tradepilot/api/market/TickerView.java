package ai.tradepilot.api.market;

import ai.tradepilot.common.domain.Ticker;
import ai.tradepilot.marketdata.live.LivePrice;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * JSON shape of one price for the web UI.
 *
 * <p>Prices are sent as strings, not JSON numbers: JavaScript parses numbers as 64-bit floats, so
 * {@code 0.1 + 0.2} style rounding would creep in. The UI formats the exact decimal text instead.
 *
 * @param symbol instrument symbol
 * @param lastPrice last traded price
 * @param markPrice mark price
 * @param bestBid best bid, {@code null} if unknown
 * @param bestAsk best ask, {@code null} if unknown
 * @param volume24h rolling 24 hour volume
 * @param timestamp exchange time of the snapshot
 * @param stale {@code true} if the price is too old to trust
 */
public record TickerView(
    String symbol,
    String lastPrice,
    String markPrice,
    String bestBid,
    String bestAsk,
    String volume24h,
    Instant timestamp,
    boolean stale) {

  /**
   * Converts a live price.
   *
   * @param price price with staleness flag
   * @return the view
   */
  public static TickerView from(LivePrice price) {
    return from(price.ticker(), price.stale());
  }

  /**
   * Converts a ticker.
   *
   * @param ticker snapshot
   * @param stale staleness flag
   * @return the view
   */
  public static TickerView from(Ticker ticker, boolean stale) {
    return new TickerView(
        ticker.symbol(),
        text(ticker.lastPrice()),
        text(ticker.markPrice()),
        text(ticker.bestBid()),
        text(ticker.bestAsk()),
        text(ticker.volume24h()),
        ticker.timestamp(),
        stale);
  }

  /** Renders a decimal without exponent notation, or {@code null}. */
  private static String text(BigDecimal value) {
    return value == null ? null : value.toPlainString();
  }
}
