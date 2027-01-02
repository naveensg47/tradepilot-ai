package ai.tradepilot.backtest.tradefilm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.backtest.mapreplay.MapReplayService;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.CandleRepository;
import ai.tradepilot.signal.basis.StrategyBasis;
import ai.tradepilot.signal.basis.StrategyBasisReader;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** Putting the film of a trade together (ADR-0206). */
class TradeFilmsTest {

  private static final UUID USER = UUID.randomUUID();
  private static final Instant OPENED = Instant.parse("2026-12-29T10:00:00Z");

  private final TradeFilmSource source = mock(TradeFilmSource.class);
  private final StrategyBasisReader strategies = mock(StrategyBasisReader.class);
  private final MapReplayService minutes = mock(MapReplayService.class);
  private final CandleRepository stored = mock(CandleRepository.class);
  private final TradeFilms films =
      new TradeFilms(
          source,
          strategies,
          minutes,
          stored,
          Clock.fixed(Instant.parse("2027-01-02T00:00:00Z"), ZoneOffset.UTC));

  @Test
  void aShortTradePlaysInMinutesAtTheTradesPricesWithItsPlanFirst() {
    trade(Duration.ofMinutes(20), new BigDecimal("5.5"));
    Instant planned = OPENED.minus(Duration.ofHours(3));
    FilmStep plan = new FilmStep(planned, FilmStep.Kind.PLAN, null, "Support holds");
    FilmStep filled = new FilmStep(OPENED, FilmStep.Kind.TRADE, "FILLED", "x");
    when(source.steps(any())).thenReturn(List.of(filled, plan));
    FilmStep read = read(planned.minusMillis(1), "LONG");
    when(source.reads("XAUTUSD", planned, OPENED.plus(Duration.ofMinutes(20))))
        .thenReturn(List.of(read));
    when(minutes.oneMinuteCandles(eq("XAUTUSD"), any(), any()))
        .thenReturn(List.of(candle(OPENED.minusSeconds(600), Timeframe.M1)));

    TradeFilm film = films.film(USER, 7).orElseThrow();

    assertThat(film.candleSeconds()).isEqualTo(60);
    assertThat(film.from()).isEqualTo(OPENED.minus(Duration.ofMinutes(30)));
    assertThat(film.candles().getFirst().close()).isEqualTo(3605.5);
    assertThat(film.steps()).containsExactly(read, plan, filled);
    assertThat(film.note()).contains("5.5 points").doesNotContain("Shorter");
  }

  @Test
  void anOldTradeUsesTheStoredCandlesThatReachBackFarEnough() {
    trade(Duration.ofHours(1), BigDecimal.ZERO);
    when(minutes.oneMinuteCandles(any(), any(), any()))
        .thenReturn(List.of(candle(OPENED.plusSeconds(60), Timeframe.M1)));
    when(stored.findRange(any(), eq(Timeframe.M5), any(), any())).thenReturn(List.of());
    when(stored.findRange(any(), eq(Timeframe.M15), any(), any()))
        .thenReturn(List.of(candle(OPENED.minusSeconds(900), Timeframe.M15)));

    TradeFilm film = films.film(USER, 7).orElseThrow();

    assertThat(film.candleSeconds()).isEqualTo(900);
    assertThat(film.note()).startsWith("Shorter candles");
  }

  @Test
  void aLongTradeShowsOnlyTheReadsThatChangedTheViewAndItsRule() {
    trade(Duration.ofDays(3), BigDecimal.ZERO);
    when(source.reads(any(), any(), any()))
        .thenReturn(
            IntStream.range(0, 30)
                .mapToObj(i -> read(OPENED.plusSeconds(900L * i), i < 20 ? "LONG" : "NONE"))
                .toList());
    when(strategies.byDecision(any()))
        .thenReturn(
            Map.of(
                70L,
                new StrategyBasis(
                    "X",
                    "5-day breakout",
                    "It waits.",
                    StrategyBasis.Origin.FIXED_RULE,
                    "",
                    null)));

    List<FilmStep> steps = films.film(USER, 7).orElseThrow().steps();

    assertThat(steps).extracting(FilmStep::code).containsExactly(null, "LONG", "NONE");
    assertThat(steps.getFirst().text()).isEqualTo("5-day breakout. It waits.");
  }

  @Test
  void theCandleGrowsWithTheTrade() {
    assertThat(TradeFilms.size(Duration.ofHours(6))).isEqualTo(Timeframe.M1);
    assertThat(TradeFilms.size(Duration.ofHours(30))).isEqualTo(Timeframe.M5);
    assertThat(TradeFilms.size(Duration.ofDays(400))).isEqualTo(Timeframe.H4);
  }

  @Test
  void aRunningTradeHasNoFilmAndAnotherAccountsIsNotFound() {
    when(source.trade(USER, 7))
        .thenReturn(
            Optional.of(new FilmedTrade(7, 70, "XAUTUSD", null, OPENED, null, BigDecimal.ZERO)));
    assertThatThrownBy(() -> films.film(USER, 7)).isInstanceOf(IllegalStateException.class);
    assertThat(films.film(UUID.randomUUID(), 7)).isEmpty();
  }

  /** Trade 7, held for a while. */
  private void trade(Duration held, BigDecimal shift) {
    when(source.trade(USER, 7))
        .thenReturn(
            Optional.of(new FilmedTrade(7, 70, "XAUTUSD", 5L, OPENED, OPENED.plus(held), shift)));
  }

  /** A read of the AI. */
  private static FilmStep read(Instant at, String direction) {
    return new FilmStep(at, FilmStep.Kind.READ, direction, "view");
  }

  /** A flat candle at 3600. */
  private static Candle candle(Instant at, Timeframe size) {
    BigDecimal p = new BigDecimal("3600");
    return new Candle("XAUTUSD", size, at, p, p, p, p, BigDecimal.ONE);
  }
}
