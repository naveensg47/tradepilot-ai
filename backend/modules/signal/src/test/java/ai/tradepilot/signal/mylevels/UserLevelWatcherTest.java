package ai.tradepilot.signal.mylevels;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.common.domain.Ticker;
import ai.tradepilot.marketdata.live.RealMarketPriceEvent;
import ai.tradepilot.marketdata.live.TickerUpdatedEvent;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

/**
 * The trader's chart levels are judged on the real market's price, not the testnet's (ADR-0111).
 */
class UserLevelWatcherTest {

  private static final Instant NOW = Instant.parse("2026-12-29T09:00:00Z");
  private static final UserLevel LEVEL =
      new UserLevel(1L, new UUID(0, 1), "XAUTUSD", new BigDecimal("3600"), null, NOW, NOW, null);

  @Test
  void onlyTheRealMarketsPriceMovesTheBook() {
    try (var app = new AnnotationConfigApplicationContext()) {
      UserLevelBook book = new UserLevelBook();
      book.replace(List.of(LEVEL));
      app.registerBean(
          UserLevelWatcher.class,
          () -> new UserLevelWatcher(book, app, Clock.fixed(NOW, ZoneOffset.UTC)));
      app.refresh();

      app.publishEvent(new RealMarketPriceEvent("XAUTUSD", new BigDecimal("3597"), NOW, true));
      // The testnet trades 4 points higher: past the level, which the real market has not reached.
      app.publishEvent(new TickerUpdatedEvent(testnetPrice("3601")));

      assertThat(book.levels("XAUTUSD").getFirst().lastReachedAt()).isNull();
      assertThat(book.distance(LEVEL)).hasValue(3.0);

      app.publishEvent(new RealMarketPriceEvent("XAUTUSD", new BigDecimal("3600.5"), NOW, true));

      assertThat(book.levels("XAUTUSD").getFirst().lastReachedAt()).isEqualTo(NOW);
    }
  }

  /** A tick of the exchange that gets the orders. */
  private static Ticker testnetPrice(String price) {
    BigDecimal p = new BigDecimal(price);
    return new Ticker("XAUTUSD", p, p, p, p, BigDecimal.ONE, NOW);
  }
}
