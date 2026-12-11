package ai.tradepilot.signal.ailed;

import ai.tradepilot.common.domain.Ticker;
import ai.tradepilot.marketdata.live.TickerUpdatedEvent;
import java.math.BigDecimal;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Watches every live price for the ready trades (ADR-0039) and hands a trade whose trigger traded
 * to {@link ReadyTradeFirer} on its own thread. Runs many times a second, so it only looks the
 * instrument up in the in-memory book.
 */
@Component
public class ReadyTradeWatcher {

  private final ReadyTradeBook book;
  private final ReadyTradeFirer firer;

  /**
   * @param book the ready trades
   * @param firer turns a triggered trade into a signal
   */
  public ReadyTradeWatcher(ReadyTradeBook book, ReadyTradeFirer firer) {
    this.book = book;
    this.firer = firer;
  }

  /**
   * Checks the instrument's ready trades against the new price.
   *
   * @param event the price update
   */
  @EventListener
  public void onTicker(TickerUpdatedEvent event) {
    Ticker t = event.ticker();
    BigDecimal price = t.markPrice() != null ? t.markPrice() : t.lastPrice();
    if (t.symbol() == null || price == null) {
      return;
    }
    for (ArmedTrade fired : book.onPrice(t.symbol(), price.doubleValue())) {
      firer.fireAsync(fired, price.doubleValue());
    }
  }
}
