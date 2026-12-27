package ai.tradepilot.signal.ailed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.analysis.judge.ReadyTrade;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.marketdata.live.RealMarketPriceEvent;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** When a waiting trade gets a heads-up, and what keeps the phone quiet (ADR-0152). */
class ReadyTradeNearWatcherTest {

  private static final Instant T = Instant.parse("2026-12-27T09:00:00Z");

  private final ReadyTradeBook book = mock(ReadyTradeBook.class);
  private final Clock clock = mock(Clock.class);
  private final List<Object> published = new ArrayList<>();
  private final ReadyTradeNearWatcher watcher =
      new ReadyTradeNearWatcher(
          book, new ReadyTradeNearSettings(1.0, Duration.ofMinutes(60), 6), published::add, clock);

  @BeforeEach
  void startAtNine() {
    when(clock.instant()).thenReturn(T);
  }

  @Test
  void saysSoOnceWhenThePriceComesWithinOneRange() {
    waiting("XAUTUSD", buy(1, 4020, 4000));

    price("XAUTUSD", 4014);
    assertThat(published).as("6 points away, one range is 5").isEmpty();
    price("XAUTUSD", 4016);
    price("XAUTUSD", 4017);

    assertThat(published)
        .singleElement()
        .isInstanceOfSatisfying(
            ReadyTradeNearEvent.class,
            e -> {
              assertThat(e.trade().id()).isEqualTo(1);
              assertThat(e.pointsAway()).isEqualTo(4);
            });
  }

  @Test
  void aTriggerBelowThePriceIsNearedFromAbove() {
    waiting("XAUTUSD", buy(1, 3980, 4000));

    price("XAUTUSD", 3984);

    assertThat(published).hasSize(1);
  }

  @Test
  void aTradeArmedCloseByIsSilentUntilHalfTheWayIsCovered() {
    waiting("XAUTUSD", buy(1, 4004, 4000));

    price("XAUTUSD", 4001);
    assertThat(published).isEmpty();
    price("XAUTUSD", 4002);
    assertThat(published).hasSize(1);
  }

  @Test
  void aReachedOrExpiredTradeIsNotAnnounced() {
    waiting("XAUTUSD", buy(1, 4020, 4000));

    price("XAUTUSD", 4020.5);
    when(clock.instant()).thenReturn(T.plus(Duration.ofHours(5)));
    price("XAUTUSD", 4018);

    assertThat(published).isEmpty();
  }

  @Test
  void aMarketStaysQuietForAnHourEvenForANewTradeAndMarketsDoNotShareIt() {
    waiting("XAUTUSD", buy(1, 4020, 4000));
    waiting("BTCUSD", buy(3, 4020, 4000));

    price("XAUTUSD", 4018);
    waiting("XAUTUSD", buy(2, 4021, 4000));
    when(clock.instant()).thenReturn(T.plus(Duration.ofMinutes(59)));
    price("XAUTUSD", 4018);
    price("BTCUSD", 4018);
    assertThat(published).hasSize(2);

    when(clock.instant()).thenReturn(T.plus(Duration.ofMinutes(60)));
    price("XAUTUSD", 4018);
    assertThat(published).hasSize(3);
  }

  @Test
  void aMarketGetsAtMostSixInTwentyFourHours() {
    for (int hour = 0; hour < 24; hour++) {
      Instant now = T.plus(Duration.ofHours(hour));
      when(clock.instant()).thenReturn(now);
      waiting("XAUTUSD", buy(hour, 4020, 4000, now));
      price("XAUTUSD", 4018);
    }
    assertThat(published).hasSize(6);

    Instant nextDay = T.plus(Duration.ofHours(24));
    when(clock.instant()).thenReturn(nextDay);
    waiting("XAUTUSD", buy(24, 4020, 4000, nextDay));
    price("XAUTUSD", 4018);
    assertThat(published).hasSize(7);
  }

  private void waiting(String symbol, ArmedTrade trade) {
    when(book.waiting(symbol)).thenReturn(List.of(trade));
  }

  private void price(String symbol, double price) {
    watcher.onPrice(
        new RealMarketPriceEvent(symbol, BigDecimal.valueOf(price), clock.instant(), true));
  }

  private static ArmedTrade buy(long id, double trigger, double priceAtArming) {
    return buy(id, trigger, priceAtArming, T);
  }

  /** A buy with an average range of 5 points that waits four hours. */
  private static ArmedTrade buy(long id, double trigger, double priceAtArming, Instant at) {
    ReadyTrade idea =
        new ReadyTrade(
            Direction.LONG,
            SetupType.BREAKOUT,
            3,
            trigger,
            trigger - 8,
            trigger + 10,
            0,
            0,
            240,
            "test");
    return new ArmedTrade(
        id, "XAUTUSD", 1, idea, 3, 5, priceAtArming, at, at.plus(Duration.ofHours(4)));
  }
}
