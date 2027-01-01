package ai.tradepilot.backtest.pastday;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.backtest.pastday.PastDayGame.Score;
import ai.tradepilot.common.domain.TradingStyle;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** Hidden days never come back, and the AI's result may arrive after the game (ADR-0202). */
class PastDayGamesTest {

  private static final UUID USER = UUID.randomUUID();
  private static final LocalDate DAY = LocalDate.of(2026, 12, 30);
  private static final Instant AT = Instant.parse("2026-12-30T06:00:00Z");

  private final PastDayService days = mock(PastDayService.class);
  private final PastDayRepository runs = mock(PastDayRepository.class);
  private final PastDayGameRepository stored = mock(PastDayGameRepository.class);
  private final PastDayGames games = new PastDayGames(days, runs, stored, Clock.systemUTC());

  @Test
  void offersOnlyDaysNotPlayedYet() {
    when(days.markets())
        .thenReturn(
            List.of(new DayMarket("BTCUSD", "Bitcoin", "DELTA", List.of(DAY, DAY.minusDays(1)))));
    when(days.replayer(any(), any())).thenReturn(mock(DayReplayer.class));
    when(stored.played(USER, "BTCUSD")).thenReturn(Set.of(DAY));
    assertThat(games.hidden(USER, "BTCUSD")).isEqualTo(DAY.minusDays(1));

    when(stored.played(USER, "BTCUSD")).thenReturn(Set.of(DAY, DAY.minusDays(1)));
    assertThatThrownBy(() -> games.hidden(USER, "BTCUSD"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("every day");
    assertThatThrownBy(() -> games.hidden(USER, "OTHER"))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void skipsADayWithoutPricesAndNeverNamesIt() {
    LocalDate good = DAY.minusDays(1);
    when(days.markets())
        .thenReturn(List.of(new DayMarket("BTCUSD", "Bitcoin", "DELTA", List.of(DAY, good))));
    when(stored.played(USER, "BTCUSD")).thenReturn(Set.of());
    DayReplayer replayer = mock(DayReplayer.class);
    when(days.replayer(any(), any())).thenReturn(replayer);
    when(replayer.chart("BTCUSD", DAY)).thenThrow(new IllegalStateException("none on " + DAY));
    assertThat(games.hidden(USER, "BTCUSD")).isEqualTo(good);

    when(replayer.chart("BTCUSD", good)).thenThrow(new IllegalStateException("none on " + good));
    assertThatThrownBy(() -> games.hidden(USER, "BTCUSD"))
        .hasMessageContaining("does not answer")
        .hasMessageNotContaining("2026");
  }

  @Test
  void addsTheAisResultWhenItTradedTheDayLater() {
    Score own = new Score(BigDecimal.TEN, 1, 1);
    PastDayGame game = new PastDayGame(USER, "BTCUSD", DAY, "USD", List.of(), own, own, null, AT);
    when(stored.games(USER)).thenReturn(List.of(game));
    when(runs.newest(USER, "BTCUSD", DAY)).thenReturn(Optional.empty());
    assertThat(games.games(USER).getFirst().ai()).isNull();

    PastDayRun run = mock(PastDayRun.class);
    when(run.status()).thenReturn(PastDayRun.Status.DONE);
    when(run.answers()).thenReturn(List.of());
    when(runs.newest(USER, "BTCUSD", DAY)).thenReturn(Optional.of(run));
    DayReplayer replayer = mock(DayReplayer.class);
    when(days.replayer("BTCUSD", DAY)).thenReturn(replayer);
    when(replayer.answers(any(), any(), any()))
        .thenReturn(new DayResult(List.of(trade("-30"), trade("50")), List.of(), List.of()));

    Score ai = games.games(USER).getFirst().ai();

    assertThat(ai).isEqualTo(new Score(new BigDecimal("20"), 2, 1));
    verify(stored).settle(game, ai);
  }

  @Test
  void refusesOrdersThatMakeNoSense() {
    assertThatThrownBy(() -> order(PlayerOrder.Side.BUY, 120, 100, null))
        .hasMessageContaining("wrong sides");
    assertThatThrownBy(() -> order(PlayerOrder.Side.SELL, 120, 100, AT.minusSeconds(1)))
        .hasMessageContaining("before it is opened");
  }

  private static PlayerOrder order(
      PlayerOrder.Side side, double stop, double target, Instant close) {
    return new PlayerOrder(AT, TradingStyle.SCALP, side, stop, target, close);
  }

  private static DayTrade trade(String money) {
    return new DayTrade(
        "SCALP",
        "s",
        "BUY",
        "r",
        AT,
        1,
        null,
        null,
        AT,
        1.0,
        "STOP",
        new BigDecimal(money),
        BigDecimal.TEN);
  }
}
