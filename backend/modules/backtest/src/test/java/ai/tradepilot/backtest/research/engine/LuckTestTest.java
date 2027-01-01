package ai.tradepilot.backtest.research.engine;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.common.strategy.LuckTest;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** Many tries without skill must not pass; a real edge among them must. */
class LuckTestTest {

  private static final long DAY = 86_400;
  private static final long FROM = 1_700_000_000L;
  private static final long TO = FROM + 720 * DAY;

  @Test
  void theBestOfManyTriesWithoutSkillRarelyBeatsLuck() {
    int fooledAlone = 0;
    int fooledTogether = 0;
    int runs = 40;
    for (int run = 0; run < runs; run++) {
      List<List<SimulatedTrade>> tries = tries(100, new Random(run));
      // Judged as if it had been the only try, which is what a search without this test does.
      fooledAlone += tries.stream().anyMatch(t -> luckPct(List.of(t), t) <= 5) ? 1 : 0;
      LuckTest all = new LuckTest(FROM, TO);
      tries.forEach(all::add);
      fooledTogether += tries.stream().anyMatch(t -> all.luckPct(t) <= 5) ? 1 : 0;
    }

    assertThat(fooledAlone).isGreaterThan(runs * 3 / 4);
    // 5% of 40 runs is 2; more than 6 would be very unlikely.
    assertThat(fooledTogether).isLessThanOrEqualTo(6);
  }

  @Test
  void aStrongEdgeAmongManyTriesIsFound() {
    List<List<SimulatedTrade>> tries = tries(100, new Random(3));
    List<SimulatedTrade> skilled = trades(new Random(99), 0.5, 200);
    tries.add(skilled);

    assertThat(luckPct(tries, skilled)).isLessThanOrEqualTo(5);
  }

  @Test
  void theSameTradesLookLessSpecialAfterMoreTries() {
    List<SimulatedTrade> good = trades(new Random(5), 0.25, 200);
    List<List<SimulatedTrade>> many = tries(200, new Random(6));
    many.add(good);

    assertThat(luckPct(many, good)).isGreaterThan(luckPct(List.of(good), good));
  }

  @Test
  void copiesOfOneStrategyDoNotCountAsNewTries() {
    List<SimulatedTrade> good = trades(new Random(5), 0.25, 200);

    assertThat(luckPct(List.of(good, good, good), good)).isEqualTo(luckPct(List.of(good), good));
  }

  @Test
  void tooFewTradesOrMonthsCannotBeToldFromLuck() {
    List<SimulatedTrade> few = trades(new Random(1), 2, LuckTest.MIN_TRADES - 1);
    List<SimulatedTrade> oneMonth = new ArrayList<>();
    for (int i = 0; i < 100; i++) {
      oneMonth.add(trade(TO - i * 3600L, 2));
    }

    assertThat(luckPct(List.of(few), few)).isNull();
    assertThat(luckPct(List.of(oneMonth), oneMonth)).isNull();
    assertThat(luckPct(List.of(few), List.of())).isNull();
  }

  private static Double luckPct(List<List<SimulatedTrade>> tries, List<SimulatedTrade> one) {
    LuckTest test = new LuckTest(FROM, TO);
    tries.forEach(test::add);
    assertThat(test.tried()).isEqualTo(tries.size());
    return test.luckPct(one);
  }

  private static List<List<SimulatedTrade>> tries(int n, Random random) {
    List<List<SimulatedTrade>> out = new ArrayList<>();
    for (int i = 0; i < n; i++) {
      out.add(trades(random, 0, 120));
    }
    return out;
  }

  /** Trades spread over the history with a target of 1.5R, a stop of 1R and the given average. */
  private static List<SimulatedTrade> trades(Random random, double average, int n) {
    double winShare = (1 + average) / 2.5;
    List<SimulatedTrade> out = new ArrayList<>();
    for (int i = 0; i < n; i++) {
      out.add(trade(FROM + i * (TO - FROM) / n, random.nextDouble() < winShare ? 1.5 : -1));
    }
    return out;
  }

  private static SimulatedTrade trade(long at, double r) {
    return new SimulatedTrade(1, at, at + 3600, 100, 100 + r, r, SimulatedTrade.Exit.TARGET, 0.05);
  }
}
