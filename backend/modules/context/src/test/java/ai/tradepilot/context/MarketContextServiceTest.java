package ai.tradepilot.context;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.common.domain.DerivativesStats;
import ai.tradepilot.common.domain.MarketNews;
import ai.tradepilot.common.domain.NewsHeadline;
import ai.tradepilot.common.exchange.ExchangeException;
import ai.tradepilot.common.exchange.RealMarketStatsSource;
import ai.tradepilot.context.news.NewsService;
import ai.tradepilot.context.stories.NewsStories;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Unit tests for the cached funding and open interest lookup. */
class MarketContextServiceTest {

  private static final Instant NOW = Instant.parse("2026-12-07T10:00:00Z");
  private final RealMarketStatsSource realMarket = mock(RealMarketStatsSource.class);
  private final MarketContextService service =
      new MarketContextService(
          realMarket, mock(NewsService.class), Clock.fixed(NOW, ZoneOffset.UTC));

  @Test
  void cachesForAMinute() {
    DerivativesStats stats =
        new DerivativesStats("BTCUSD", new BigDecimal("0.01"), null, null, null, null, NOW);
    when(realMarket.stats("BTCUSD")).thenReturn(stats);

    assertThat(service.derivatives("BTCUSD")).contains(stats);
    assertThat(service.derivatives("BTCUSD")).contains(stats);
    verify(realMarket, times(1)).stats("BTCUSD");
  }

  @Test
  void exchangeFailureMeansNoContextNotAnError() {
    when(realMarket.stats("BTCUSD"))
        .thenThrow(new ExchangeException("down", "io_error", true, null));

    assertThat(service.derivatives("BTCUSD")).isEmpty();
  }

  @Test
  void bigStoriesStandAmongTheHeadlinesOnce() {
    NewsService news = mock(NewsService.class);
    NewsStories stories = mock(NewsStories.class);
    NewsHeadline war = headline("Iran strikes", NOW.minusSeconds(200_000));
    NewsHeadline own = headline("Bitcoin falls", NOW.minusSeconds(60));
    when(news.forSymbol("BTCUSD"))
        .thenReturn(
            new MarketNews(
                List.of(own, headline("Iran strikes - Reuters", NOW.minusSeconds(200_000))),
                null,
                List.of()));
    when(stories.forAi()).thenReturn(List.of(war));

    MarketContextService withStories =
        new MarketContextService(realMarket, news, null, stories, Clock.fixed(NOW, ZoneOffset.UTC));

    assertThat(withStories.news("BTCUSD").headlines()).containsExactly(own, war);
  }

  /** A headline. */
  private static NewsHeadline headline(String title, Instant at) {
    return new NewsHeadline(title, "A", null, at);
  }
}
