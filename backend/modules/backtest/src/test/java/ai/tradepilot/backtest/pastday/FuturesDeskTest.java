package ai.tradepilot.backtest.pastday;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.judge.AiTradePlan;
import ai.tradepilot.analysis.judge.ReadyTrade;
import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.backtest.aitest.PastFixtures;
import ai.tradepilot.backtest.aitest.PastMarket;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.TradingStyle;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The AI's answers about a past day are traded by the live rules, one at a time (ADR-0200). */
class FuturesDeskTest {

  private static final Instant DAY = PastFixtures.START.plus(Duration.ofDays(40));
  private static final Instant AT = DAY.plusSeconds(8100);
  private static final Instant END = DAY.plus(Duration.ofDays(1));

  private final List<Candle> walk = PastFixtures.walk(44, 7);
  private final PastMarket market = PastFixtures.market(walk, PastFixtures.NO_COSTS);
  private final double close = closeAt(AT);

  @Test
  void takesATradeAndMissesTheNextOneWhileItRuns() {
    DayAnswer first = new DayAnswer(AT, buy(close - 20, close + 900, List.of()), null);
    DayAnswer second =
        new DayAnswer(AT.plusSeconds(300), buy(close - 25, close + 25, List.of()), null);

    DayResult result = play(List.of(first, second), true);

    assertThat(result.trades()).hasSize(1);
    DayTrade trade = result.trades().getFirst();
    assertThat(trade.openedAt()).isEqualTo(AT);
    assertThat(trade.side()).isEqualTo("BUY");
    assertThat(trade.risk()).isEqualByComparingTo("100");
    assertThat(trade.ended()).isIn("STOP", "OPEN");
    assertThat(result.missed()).hasSize(1);
    assertThat(result.missed().getFirst().why()).contains("Another trade");
  }

  @Test
  void aWaitingTradeStartsAtItsPriceAndAnUnreachedOneNever() {
    ReadyTrade near = ready(close - 0.5);
    ReadyTrade far = ready(close - 400);

    DayResult result = play(List.of(new DayAnswer(AT, none(List.of(near, far)), null)), true);

    assertThat(result.trades()).as("missed: %s", result.missed()).hasSize(1);
    assertThat(result.trades().getFirst().entry()).isBetween(close - 2, close + 2);
    assertThat(result.missed()).isEmpty();
  }

  @Test
  void refusedPlansAndClosedMarketsAreShownWithTheReason() {
    DayResult tooFar =
        play(List.of(new DayAnswer(AT, buy(close - 900, close + 25, List.of()), null)), true);
    assertThat(tooFar.trades()).isEmpty();
    assertThat(tooFar.missed()).singleElement().satisfies(m -> assertThat(m.why()).isNotBlank());

    DayResult shut =
        play(List.of(new DayAnswer(AT, buy(close - 20, close + 25, List.of()), null)), false);
    assertThat(shut.trades()).isEmpty();
    assertThat(shut.missed().getFirst().why()).contains("closed");
  }

  @Test
  void theUsersOrderGoesInAtTheNextCandleAndEndsWhenClosedByHand() {
    PlayerOrder order =
        new PlayerOrder(
            AT.minusSeconds(120),
            TradingStyle.INTRADAY,
            PlayerOrder.Side.BUY,
            close - 800,
            close + 900,
            AT.plusSeconds(1500));
    PlayerOrder tight =
        new PlayerOrder(
            AT.plusSeconds(3000),
            TradingStyle.INTRADAY,
            PlayerOrder.Side.SELL,
            closeAt(AT.plusSeconds(3000)) + 0.01,
            close - 900,
            null);

    DayResult result =
        new FuturesDesk(market, at -> true).own(List.of(tight, order), END, List.of());

    assertThat(result.trades())
        .singleElement()
        .satisfies(t -> {
          assertThat(t.openedAt()).isEqualTo(AT);
          assertThat(t.entry()).isEqualTo(close);
          assertThat(t.ended()).isEqualTo("HAND");
          assertThat(t.closedAt()).isEqualTo(AT.plusSeconds(1500));
        });
    assertThat(result.missed())
        .singleElement()
        .satisfies(m -> assertThat(m.why()).contains("normal swings"));
  }

  @Test
  void aQuestionIsTheSameWhateverHappensLater() {
    List<Candle> other =
        walk.stream()
            .map(c ->
                c.closeTime().isAfter(AT)
                    ? new Candle(
                        c.symbol(),
                        c.timeframe(),
                        c.openTime(),
                        c.open().movePointLeft(1),
                        c.high().movePointLeft(1),
                        c.low().movePointLeft(1),
                        c.close().movePointLeft(1),
                        c.volume())
                    : c)
            .toList();

    assertThat(PastFixtures.market(other, PastFixtures.NO_COSTS).read(AT))
        .isPresent()
        .isEqualTo(market.read(AT));
  }

  private DayResult play(List<DayAnswer> answers, boolean open) {
    return new FuturesDesk(market, at -> open).play(answers, DAY, END, List.of());
  }

  private double closeAt(Instant at) {
    return walk.stream()
        .filter(c -> c.closeTime().equals(at))
        .findFirst()
        .orElseThrow()
        .close()
        .doubleValue();
  }

  private static ReadyTrade ready(double trigger) {
    return new ReadyTrade(
        Direction.LONG,
        SetupType.BREAK_RETEST,
        4,
        trigger,
        trigger - 20,
        trigger + 25,
        trigger + 40,
        trigger + 60,
        120,
        "A retest.",
        TradingStyle.SWING);
  }

  static SetupJudgement buy(double stop, double target, List<ReadyTrade> ready) {
    return new SetupJudgement(
        true,
        Direction.LONG,
        SetupType.BREAKOUT,
        4,
        "",
        "It rises.",
        List.of(),
        "It rises.",
        new AiTradePlan(stop, target, 0, 0, TradingStyle.SWING),
        ready);
  }

  static SetupJudgement none(List<ReadyTrade> ready) {
    return new SetupJudgement(
        false, null, SetupType.NONE, 1, "", "Quiet.", List.of(), null, null, ready);
  }
}
