package ai.tradepilot.signal.levelcalls;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.levels.LevelBehaviour;
import ai.tradepilot.analysis.levels.LevelCall;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Level calls scored against what price did next (ADR-0122). */
class LevelCallScorerTest {

  private static final Instant T0 = Instant.parse("2026-12-22T06:00:00Z");

  private static LevelCall call(LevelBehaviour expect, double level, double target) {
    return new LevelCall(level, expect, target, "why");
  }

  private static MadeLevelCall made(int minutes, LevelCall call) {
    return new MadeLevelCall(minutes, "XAUTUSD", T0.plus(Duration.ofMinutes(minutes)), call);
  }

  /** 5 minute candles given as high, low pairs. */
  private static List<Candle> candles(double... highLow) {
    List<Candle> out = new ArrayList<>();
    for (int i = 0; i < highLow.length; i += 2) {
      BigDecimal high = BigDecimal.valueOf(highLow[i]);
      BigDecimal low = BigDecimal.valueOf(highLow[i + 1]);
      out.add(
          new Candle(
              "XAUTUSD",
              Timeframe.M5,
              T0.plus(Duration.ofMinutes(5L * i / 2)),
              low,
              high,
              low,
              high,
              BigDecimal.TEN));
    }
    return out;
  }

  private static LevelCallResult result(LevelCall call, List<Candle> candles) {
    return LevelCallScorer.scoreOne(made(0, call), candles).result();
  }

  @Test
  void theSideFollowsFromTheTarget() {
    assertThat(call(LevelBehaviour.BREAK, 100, 110).fromBelow()).isTrue();
    assertThat(call(LevelBehaviour.TURN_BACK, 100, 90).fromBelow()).isTrue();
    assertThat(call(LevelBehaviour.FAKE_BREAK, 100, 110).fromBelow()).isFalse();
    assertThat(call(LevelBehaviour.BREAK, 100, 90).fromBelow()).isFalse();
  }

  @Test
  void aTurnBackIsRightWhenPriceReachesTheTargetFirst() {
    LevelCall turn = call(LevelBehaviour.TURN_BACK, 100, 90);

    assertThat(result(turn, candles(98, 95, 101, 97, 99, 89))).isEqualTo(LevelCallResult.RIGHT);
    assertThat(result(turn, candles(98, 95, 101, 97, 111, 99))).isEqualTo(LevelCallResult.WRONG);
  }

  @Test
  void aBreakOfSupportIsScoredDownwards() {
    LevelCall down = call(LevelBehaviour.BREAK, 100, 90);

    assertThat(result(down, candles(104, 101, 102, 98, 99, 90))).isEqualTo(LevelCallResult.RIGHT);
    assertThat(result(down, candles(104, 101, 102, 98, 110, 99))).isEqualTo(LevelCallResult.WRONG);
  }

  @Test
  void theCandleThatTouchesTheLevelDoesNotProveATurnBack() {
    LevelCall turn = call(LevelBehaviour.TURN_BACK, 100, 90);

    assertThat(result(turn, candles(101, 88))).isEqualTo(LevelCallResult.AT_LEVEL);
  }

  @Test
  void bothSidesInOneCandleCountsAsWrong() {
    LevelCall turn = call(LevelBehaviour.TURN_BACK, 100, 90);

    assertThat(result(turn, candles(101, 97, 111, 89))).isEqualTo(LevelCallResult.WRONG);
  }

  @Test
  void aLevelPriceNeverReachesIsNotCounted() {
    double[] quiet = new double[2 * 145];
    for (int i = 0; i < quiet.length; i += 2) {
      quiet[i] = 98;
      quiet[i + 1] = 96;
    }
    LevelCall turn = call(LevelBehaviour.TURN_BACK, 100, 90);

    assertThat(result(turn, candles(98, 96))).isEqualTo(LevelCallResult.WAITING);
    assertThat(result(turn, candles(quiet))).isEqualTo(LevelCallResult.NOT_TESTED);
  }

  @Test
  void aRepeatedCallCountsOnceAndAChangedMindReplacesIt() {
    List<Candle> candles = candles(98, 95, 98, 95, 98, 95, 101, 97, 99, 89);
    LevelCall turn = call(LevelBehaviour.TURN_BACK, 100, 90);

    assertThat(LevelCallScorer.score(List.of(made(0, turn), made(5, turn)), candles)).hasSize(1);
    assertThat(
            LevelCallScorer.score(
                List.of(made(0, call(LevelBehaviour.BREAK, 100, 110)), made(5, turn)), candles))
        .singleElement()
        .satisfies(s -> {
          assertThat(s.made().call()).isEqualTo(turn);
          assertThat(s.result()).isEqualTo(LevelCallResult.RIGHT);
        });
  }

  @Test
  void aChangedMindAfterPriceArrivedDoesNotEraseTheFirstCall() {
    List<Candle> candles = candles(98, 95, 101, 97, 101, 97, 111, 99);
    LevelCall turn = call(LevelBehaviour.TURN_BACK, 100, 90);
    LevelCall broken = call(LevelBehaviour.BREAK, 100, 110);

    assertThat(LevelCallScorer.score(List.of(made(0, turn), made(10, broken)), candles))
        .singleElement()
        .satisfies(s -> {
          assertThat(s.made().call()).isEqualTo(turn);
          assertThat(s.result()).isEqualTo(LevelCallResult.WRONG);
        });
  }

  @Test
  void theRecordSaysWhatGuessingWouldGive() {
    ScoredLevelCall right =
        new ScoredLevelCall(
            made(0, call(LevelBehaviour.TURN_BACK, 100, 90)), LevelCallResult.RIGHT, T0);
    ScoredLevelCall wrong =
        new ScoredLevelCall(
            made(0, call(LevelBehaviour.BREAK, 100, 110)), LevelCallResult.WRONG, T0);

    assertThat(LevelCallService.describe(List.of(right, wrong), 7))
        .isEqualTo(
            "Your level calls, last 7 days: 1 of 2 right (guessing gives about half);"
                + " TURN_BACK 1 of 1; BREAK 0 of 1\n");
    assertThat(LevelCallService.describe(List.of(), 7)).isEmpty();
  }
}
