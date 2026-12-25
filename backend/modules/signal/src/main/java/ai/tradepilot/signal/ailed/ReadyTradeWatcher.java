package ai.tradepilot.signal.ailed;

import ai.tradepilot.marketdata.live.RealMarketPriceEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Watches every live price for the ready trades (ADR-0039) and hands a trade whose trigger traded
 * to {@link ReadyTradeFirer} on its own thread. Runs many times a second, so it only looks the
 * instrument up in the in-memory book.
 *
 * <p>Triggers are judged on the real market's price (ADR-0113), the market the AI planned on. On
 * the testnet that comes from a second socket; the testnet's price stands in only while that socket
 * is silent. Before ADR-0113 the testnet's price fired entries the real market never reached.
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
  public void onPrice(RealMarketPriceEvent event) {
    if (event.symbol() == null || event.price() == null) {
      return;
    }
    double price = event.price().doubleValue();
    for (ArmedTrade fired : book.onPrice(event.symbol(), price)) {
      firer.fireWithSecondLookAsync(fired, price);
    }
  }
}
