package ai.tradepilot.execution.autopilot;

import ai.tradepilot.common.domain.Ticker;
import ai.tradepilot.marketdata.live.TickerUpdatedEvent;
import java.math.BigDecimal;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * The newest price of each instrument, straight from {@link TickerUpdatedEvent} (ADR-0021: trading
 * code never reads the UI stream or Redis). Used to check, just before an order is sent, that the
 * price has not already run past the stop or the target.
 */
@Component
public class LivePriceBook {

  private final Map<String, BigDecimal> prices = new ConcurrentHashMap<>();

  /**
   * Keeps the newest price; returns at once (this fires many times a second).
   *
   * @param event the price update
   */
  @EventListener
  public void onTicker(TickerUpdatedEvent event) {
    Ticker t = event.ticker();
    BigDecimal price = t.markPrice() != null ? t.markPrice() : t.lastPrice();
    if (t.symbol() != null && price != null) {
      prices.put(t.symbol(), price);
    }
  }

  /**
   * The newest price of one instrument: the mark price (what bracket stops trigger on), else the
   * last trade.
   *
   * @param symbol instrument
   * @return the price, or empty before the first update
   */
  public Optional<BigDecimal> price(String symbol) {
    return Optional.ofNullable(prices.get(symbol));
  }
}
