package ai.tradepilot.marketdata.live;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.common.domain.Ticker;
import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.common.exchange.ExchangeVenueChangedEvent;
import ai.tradepilot.common.exchange.ExchangeVenueSource;
import ai.tradepilot.common.exchange.RealMarketPriceStream;
import ai.tradepilot.common.exchange.StreamState;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.support.StaticListableBeanFactory;

/** Unit tests for {@link RealMarketPrices}: which price triggers and stops see (ADR-0113). */
class RealMarketPricesTest {

  private static final Instant NOW = Instant.parse("2026-12-21T04:00:00Z");

  private final RealMarketPriceStream stream = mock(RealMarketPriceStream.class);
  private final List<Object> published = new ArrayList<>();
  private final AtomicReference<ExchangeVenue> venue = new AtomicReference<>(ExchangeVenue.TESTNET);
  private final MovingClock clock = new MovingClock(NOW);
  private RealMarketPrices prices;

  @BeforeEach
  void setUp() {
    when(stream.state()).thenReturn(StreamState.STOPPED);
    StaticListableBeanFactory beans = new StaticListableBeanFactory();
    beans.addBean("venue", (ExchangeVenueSource) venue::get);
    ObjectProvider<ExchangeVenueSource> venues = beans.getBeanProvider(ExchangeVenueSource.class);
    prices =
        new RealMarketPrices(
            stream,
            venues,
            published::add,
            new LivePriceProperties(
                true, List.of("XAUTUSD"), Duration.ofMinutes(10), Duration.ofSeconds(30)),
            RealMarketPriceSettings.defaults(),
            clock);
  }

  @Test
  void onTheTestnetTheRealSocketIsOpenedAndItsPricesAreUsed() {
    prices.start();
    verify(stream).start(any(), any());

    prices.onTicker(ticker("3643.12"));
    prices.onExchangeTicker(new TickerUpdatedEvent(ticker("3640.65")));

    assertThat(prices.fresh("XAUTUSD")).contains(new BigDecimal("3643.12"));
    assertThat(published)
        .containsExactly(new RealMarketPriceEvent("XAUTUSD", new BigDecimal("3643.12"), NOW, true));
  }

  @Test
  void theTestnetPriceStandsInWhileTheRealSocketIsSilent() {
    prices.onTicker(ticker("3643.12"));
    clock.now = NOW.plusSeconds(6);

    prices.onExchangeTicker(new TickerUpdatedEvent(ticker("3640.65")));

    assertThat(prices.fresh("XAUTUSD")).isEmpty();
    assertThat(published.getLast())
        .isEqualTo(
            new RealMarketPriceEvent("XAUTUSD", new BigDecimal("3640.65"), clock.now, false));
  }

  @Test
  void onTheRealAccountTheMainFeedIsTheRealMarket() {
    venue.set(ExchangeVenue.LIVE);
    prices.start();
    verify(stream, never()).start(any(), any());

    prices.onExchangeTicker(new TickerUpdatedEvent(ticker("3650.00")));

    assertThat(prices.fresh("XAUTUSD")).contains(new BigDecimal("3650.00"));
    assertThat(published)
        .containsExactly(new RealMarketPriceEvent("XAUTUSD", new BigDecimal("3650.00"), NOW, true));
  }

  @Test
  void switchingToTheRealAccountClosesTheSecondSocket() {
    prices.start();
    venue.set(ExchangeVenue.LIVE);

    prices.onVenueChanged(
        new ExchangeVenueChangedEvent(ExchangeVenue.TESTNET, ExchangeVenue.LIVE, NOW));

    verify(stream).stop();
  }

  private Ticker ticker(String mark) {
    return new Ticker("XAUTUSD", new BigDecimal(mark), new BigDecimal(mark), null, null, null, NOW);
  }

  /** A clock tests can move. */
  private static final class MovingClock extends Clock {
    private Instant now;

    MovingClock(Instant now) {
      this.now = now;
    }

    @Override
    public ZoneId getZone() {
      return ZoneId.of("UTC");
    }

    @Override
    public Clock withZone(ZoneId zone) {
      return this;
    }

    @Override
    public Instant instant() {
      return now;
    }
  }
}
