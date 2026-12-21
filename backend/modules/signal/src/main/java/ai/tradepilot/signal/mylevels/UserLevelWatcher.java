package ai.tradepilot.signal.mylevels;

import ai.tradepilot.common.domain.Ticker;
import ai.tradepilot.marketdata.live.TickerUpdatedEvent;
import java.math.BigDecimal;
import java.time.Clock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Watches every live price for the trader's chart levels (ADR-0111) and publishes {@link
 * UserLevelReachedEvent} when one is reached. Uses the same price as the ready-trade watcher (mark
 * price, else last trade) and only looks at the in-memory book, so the feed is never held up; the
 * alert and the database write happen on other threads.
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
  public void onTicker(TickerUpdatedEvent event) {
    Ticker t = event.ticker();
    BigDecimal price = t.markPrice() != null ? t.markPrice() : t.lastPrice();
    if (t.symbol() == null || price == null) {
      return;
    }
    for (UserLevelReachedEvent reached :
        book.onPrice(t.symbol(), price.doubleValue(), clock.instant())) {
      log.info(
          "Your level {} {} reached at {} ({})",
          reached.level().symbol(),
          reached.level().price().toPlainString(),
          price.toPlainString(),
          reached.fromBelow() ? "from below" : "from above");
      events.publishEvent(reached);
    }
  }
}
