package ai.tradepilot.signal.mylevels;

import ai.tradepilot.marketdata.live.RealMarketPriceEvent;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Watches every live price for the trader's chart levels (ADR-0111) and publishes {@link
 * UserLevelReachedEvent} when one is reached. It only looks at the in-memory book, so the feed is
 * never held up; the alert and the database write happen on other threads.
 *
 * <p>Uses the same price as the ready-trade watcher: the real market's (ADR-0113). The trader draws
 * levels on the real market's chart and the AI reads the distance to them next to real-market
 * candles, so the testnet's own price would be several points off for both.
 */
@Component
public class UserLevelWatcher {

  private static final Logger log = LoggerFactory.getLogger(UserLevelWatcher.class);

  private final UserLevelBook book;
  private final ApplicationEventPublisher events;
  private final Clock clock;

  /**
   * @param book the owner's levels in memory
   * @param events event publisher
   * @param clock time source
   */
  public UserLevelWatcher(UserLevelBook book, ApplicationEventPublisher events, Clock clock) {
    this.book = book;
    this.events = events;
    this.clock = clock;
  }

  /**
   * Checks the instrument's levels against the new price.
   *
   * @param event the price update
   */
  @EventListener
  public void onPrice(RealMarketPriceEvent event) {
    if (event.symbol() == null || event.price() == null) {
      return;
    }
    for (UserLevelReachedEvent reached :
        book.onPrice(event.symbol(), event.price().doubleValue(), clock.instant())) {
      log.info(
          "Your level {} {} reached at {} ({})",
          reached.level().symbol(),
          reached.level().price().toPlainString(),
          event.price().toPlainString(),
          reached.fromBelow() ? "from below" : "from above");
      events.publishEvent(reached);
    }
  }
}
