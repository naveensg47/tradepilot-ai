package ai.tradepilot.indexes;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** Candles for playing back a paper trade (ADR-0206). */
class IndexTradeFilmsTest {

  private static final Instant OPENED = Instant.parse("2027-01-04T05:00:00Z");

  private final IndexCandles feed = mock(IndexCandles.class);

  @Test
  void aScalpPlaysInMinutesAndIsReadOnce() {
    IndexTradeFilms films = films("2027-01-05T00:00:00Z");
    when(feed.past(eq("^NSEI"), any(), any()))
        .thenReturn(series(OPENED.minus(Duration.ofHours(2)), Duration.ofMinutes(1), 300));

    IndexTradeFilms.Film film =
        films.around("P1", "^NSEI", OPENED, OPENED.plus(Duration.ofMinutes(20)));
    films.around("P1", "^NSEI", OPENED, OPENED.plus(Duration.ofMinutes(20)));

    assertThat(film.length()).isEqualTo(Duration.ofMinutes(1));
    assertThat(film.from()).isEqualTo(OPENED.minus(Duration.ofMinutes(30)));
    assertThat(film.candles()).as("40 before, 30 + 20 + 30 of the film").hasSize(120);
    assertThat(film.shortened()).isFalse();
    verify(feed, times(1)).past(any(), any(), any());
  }

  @Test
  void anOldScalpPlaysInLongerCandles() {
    when(feed.longest("^NSEI", CandleInterval.M5)).thenThrow(new IllegalStateException("429"));
    when(feed.longest("^NSEI", CandleInterval.M15))
        .thenReturn(series(OPENED.minus(Duration.ofHours(2)), Duration.ofMinutes(15), 20));

    IndexTradeFilms.Film film =
        films("2027-02-20T00:00:00Z")
            .around("P1", "^NSEI", OPENED, OPENED.plus(Duration.ofMinutes(20)));

    assertThat(film.length()).isEqualTo(Duration.ofMinutes(15));
    assertThat(film.shortened()).isTrue();
    verify(feed, never()).past(any(), any(), any());
  }

  @Test
  void withoutCandlesTheFilmIsEmpty() {
    assertThat(
            films("2027-01-05T00:00:00Z")
                .around("P1", "^NSEI", OPENED, OPENED.plusSeconds(60))
                .candles())
        .isEmpty();
  }

  private IndexTradeFilms films(String now) {
    return new IndexTradeFilms(feed, Clock.fixed(Instant.parse(now), ZoneOffset.UTC));
  }

  /** Flat candles one after another. */
  private static List<Candle> series(Instant from, Duration step, int n) {
    return IntStream.range(0, n)
        .mapToObj(i -> new Candle(from.plus(step.multipliedBy(i)), 1, 1, 1, 1))
        .toList();
  }
}
