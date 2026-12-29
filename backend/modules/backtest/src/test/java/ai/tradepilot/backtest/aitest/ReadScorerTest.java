package ai.tradepilot.backtest.aitest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import ai.tradepilot.analysis.judge.AiTradePlan;
import ai.tradepilot.analysis.judge.ReadyTrade;
import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.TradingStyle;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Answers are scored with the live rules against what followed (ADR-0137). */
class ReadScorerTest {

  private static final Instant AT = PastFixtures.START.plus(Duration.ofDays(40)).plusSeconds(8100);

  private final List<Candle> walk = PastFixtures.walk(48, 7);
  private final PastMarket market = PastFixtures.market(walk, PastFixtures.NO_COSTS);
  private final ReadScorer scorer = new ReadScorer(AiTestSettings.defaults(), (s, t) -> true);
  private final double close = closeAt(AT);

  @Test
  void scoresTheForecastAgainstThePriceFourHoursLater() {
    ReadScore score = scorer.score(market, AT, 70, noTrade(List.of())).orElseThrow();

    double later = closeAt(AT.plus(Duration.ofHours(4)));
    assertThat(score.movePct()).isCloseTo((later - close) / close * 100, within(1e-9));
    assertThat(score.saidHigher()).isTrue();
    assertThat(score.trades()).isEmpty();
  }

  @Test
  void aTradeAtTheCloseIsFollowedNextToRandomOnes() {
    ReadScore score = scorer.score(market, AT, 60, buy(close - 20, close + 25)).orElseThrow();

    assertThat(score.trades()).hasSize(1);
    TradeScore trade = score.trades().getFirst();
    assertThat(trade.waiting()).isFalse();
    assertThat(trade.enteredAt()).isEqualTo(AT);
    assertThat(trade.entry()).isCloseTo(close, within(0.01));
    assertThat(trade.stop()).isLessThanOrEqualTo(close - 19.9);
    assertThat(trade.chanceWon()).isBetween(0.0, 1.0);
    // The same answer always gets the same score.
    assertThat(scorer.score(market, AT, 60, buy(close - 20, close + 25))).contains(score);
  }

  @Test
  void aPlanTheLiveRulesRefuseIsNotFollowed() {
    ReadScore score = scorer.score(market, AT, 60, buy(close - 900, close + 25)).orElseThrow();

    assertThat(score.trades()).isEmpty();
    assertThat(score.refused()).isEqualTo(1);
  }

  @Test
  void waitingTradesCountOnlyWhenTheirPriceComesAndOnOneSide() {
    ReadyTrade far = ready(Direction.LONG, 5, close - 400);
    ReadyTrade otherSide = ready(Direction.SHORT, 3, close + 1);
    ReadScore none = scorer.score(market, AT, 60, noTrade(List.of(far, otherSide))).orElseThrow();
    assertThat(none.notReached()).as("only the stronger side waits").isEqualTo(1);
    assertThat(none.trades()).isEmpty();

    ReadyTrade near = ready(Direction.LONG, 4, close - 0.5);
    ReadScore some = scorer.score(market, AT, 60, noTrade(List.of(near))).orElseThrow();
    assertThat(some.trades()).hasSize(1);
    assertThat(some.trades().getFirst().waiting()).isTrue();
    assertThat(some.trades().getFirst().enteredAt()).isAfterOrEqualTo(AT);
  }

  @Test
  void noScoreWithoutTheCandlesAfterwards() {
    Instant tooLate = walk.getLast().closeTime().minusSeconds(3600);
    assertThat(scorer.score(market, tooLate, 60, noTrade(List.of()))).isEmpty();
  }

  private double closeAt(Instant at) {
    return walk.stream()
        .filter(c -> c.closeTime().equals(at))
        .findFirst()
        .orElseThrow()
        .close()
        .doubleValue();
  }

  private static ReadyTrade ready(Direction side, int conviction, double trigger) {
    int sign = side.sign();
    return new ReadyTrade(
        side,
        SetupType.BREAK_RETEST,
        conviction,
        trigger,
        trigger - 20 * sign,
        trigger + 25 * sign,
        trigger + 40 * sign,
        trigger + 60 * sign,
        240,
        "test",
        TradingStyle.SWING);
  }

  private static SetupJudgement buy(double stop, double target) {
    return new SetupJudgement(
        true,
        Direction.LONG,
        SetupType.BREAKOUT,
        4,
        "",
        "test",
        List.of(),
        null,
        new AiTradePlan(stop, target, target + 15, target + 30, TradingStyle.SWING));
  }

  private static SetupJudgement noTrade(List<ReadyTrade> ready) {
    return new SetupJudgement(
        false, null, SetupType.NONE, 1, "", "test", List.of(), null, null, ready);
  }
}
