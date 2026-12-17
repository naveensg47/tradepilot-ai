package ai.tradepilot.backtest.research.engine;

import static ai.tradepilot.analysis.setup.TestBars.bar;
import static ai.tradepilot.analysis.setup.TestBars.flat;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import ai.tradepilot.analysis.setup.Bars;
import ai.tradepilot.analysis.setup.TestBars;
import ai.tradepilot.backtest.research.engine.SimulatedTrade.Exit;
import java.time.Instant;
import java.time.ZoneId;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Pessimistic fills, costs in R, break-even timing and the account's limits. */
class FastSimulatorTest {

  private static final CostModel FREE = new CostModel(0, 0, 0, 0);
  private static final TradingRules RULES =
      new TradingRules(4, 6, 2, 3600, ZoneId.of("Asia/Kolkata"), false);
  private static final ExitPlan PLAN = new ExitPlan(100, 200, 0, 10);

  @Test
  void entersAtTheNextOpenAndTakesTheTarget() {
    Bars bars = TestBars.of(flat(1000), flat(1000), bar(1000, 1210, 990, 1200), flat(1200));
    List<SimulatedTrade> trades = FastSimulator.run(bars, signal(4, 0), PLAN, FREE, RULES, 0);

    assertThat(trades).hasSize(1);
    SimulatedTrade t = trades.getFirst();
    assertThat(t.entryPrice()).isEqualTo(1000);
    assertThat(t.reason()).isEqualTo(Exit.TARGET);
    assertThat(t.r()).isCloseTo(2.0, within(1e-9));
  }

  @Test
  void whenOneCandleReachesStopAndTargetTheStopWins() {
    Bars bars = TestBars.of(flat(1000), flat(1000), bar(1000, 1250, 850, 1000), flat(1000));
    SimulatedTrade t = FastSimulator.run(bars, signal(4, 0), PLAN, FREE, RULES, 0).getFirst();

    assertThat(t.reason()).isEqualTo(Exit.STOP);
    assertThat(t.r()).isCloseTo(-1.0, within(1e-9));
  }

  @Test
  void aGapThroughTheStopFillsAtTheOpen() {
    Bars bars = TestBars.of(flat(1000), bar(1000, 1001, 999, 1000), bar(850, 860, 840, 850));
    SimulatedTrade t = FastSimulator.run(bars, signal(3, 0), PLAN, FREE, RULES, 0).getFirst();

    assertThat(t.exitPrice()).isEqualTo(850);
    assertThat(t.r()).isCloseTo(-1.5, within(1e-9));
  }

  @Test
  void feesAndSlippageAreChargedInR() {
    CostModel costs = new CostModel(0.0002, 0.0005, 0.18, 1);
    Bars bars = TestBars.of(flat(1000), flat(1000), bar(1000, 1300, 1000, 1250), flat(1250));
    SimulatedTrade t = FastSimulator.run(bars, signal(4, 0), PLAN, costs, RULES, 0).getFirst();

    double entry = 1001;
    double target = entry + 200;
    double fees = entry * 0.0005 * 1.18 + target * 0.0002 * 1.18;
    assertThat(t.entryPrice()).isEqualTo(entry);
    assertThat(t.r()).isCloseTo((200 - fees) / 100, within(1e-9));
  }

  @Test
  void breakEvenCountsFromTheNextCandle() {
    ExitPlan plan = new ExitPlan(100, 300, 1.0, 10);
    // Candle 2 reaches +1R then falls to -1R in the same candle: the old stop still applies.
    Bars sameCandle = TestBars.of(flat(1000), flat(1000), bar(1000, 1100, 900, 950), flat(950));
    assertThat(
            FastSimulator.run(sameCandle, signal(4, 0), plan, FREE, RULES, 0).getFirst().reason())
        .isEqualTo(Exit.STOP);

    // Reaching +1R first, then falling back on the next candle, exits at the entry.
    Bars nextCandle =
        TestBars.of(flat(1000), flat(1000), bar(1000, 1100, 1000, 1080), bar(1080, 1080, 900, 950));
    SimulatedTrade t = FastSimulator.run(nextCandle, signal(4, 0), plan, FREE, RULES, 0).getFirst();
    assertThat(t.reason()).isEqualTo(Exit.BREAK_EVEN);
    assertThat(t.r()).isCloseTo(0, within(1e-9));
  }

  @Test
  void aTradeThatGoesNowhereEndsAtTheTimeStop() {
    ExitPlan plan = new ExitPlan(100, 200, 0, 2);
    Bars bars = TestBars.of(flat(1000), flat(1000), flat(1010), flat(1020), flat(1030));
    SimulatedTrade t = FastSimulator.run(bars, signal(5, 0), plan, FREE, RULES, 0).getFirst();

    assertThat(t.reason()).isEqualTo(Exit.TIME);
    // Entered at the open of candle 1, held for candles 1 and 2.
    assertThat(t.exitPrice()).isEqualTo(1010);
  }

  @Test
  void twoLossesInARowStartABreak() {
    // Signals on every candle; each trade loses on the candle after its entry.
    double[][] rows = new double[12][];
    for (int i = 0; i < rows.length; i++) {
      rows[i] = i % 2 == 0 ? flat(1000) : bar(1000, 1000, 880, 1000);
    }
    Bars bars = TestBars.of(rows);
    byte[] all = new byte[rows.length];
    java.util.Arrays.fill(all, (byte) 1);

    List<SimulatedTrade> trades = FastSimulator.run(bars, all, PLAN, FREE, RULES, 0);

    // Two losses, then a 60-minute break (4 candles of 15 m) before the next entry.
    assertThat(trades).hasSizeGreaterThanOrEqualTo(2);
    long secondExit = trades.get(1).exitTime();
    if (trades.size() > 2) {
      assertThat(trades.get(2).entryTime()).isGreaterThanOrEqualTo(secondExit + 3600);
    }
  }

  @Test
  void noEntriesWhileGoldIsClosedForTheWeekend() {
    TradingRules gold = new TradingRules(4, 6, 2, 3600, ZoneId.of("Asia/Kolkata"), true);
    long saturday = Instant.parse("2026-11-07T12:00:00Z").getEpochSecond();
    Bars bars = TestBars.ofAt(saturday, flat(1000), flat(1000), bar(1000, 1300, 1000, 1250));

    assertThat(FastSimulator.run(bars, signal(3, 0), PLAN, FREE, gold, 0)).isEmpty();
    assertThat(FastSimulator.run(bars, signal(3, 0), PLAN, FREE, RULES, 0)).hasSize(1);
  }

  @Test
  void theDailyLossLimitCountsTheDaysNetResultLikeTheLiveRules() {
    // R12 parity: loss, win +2R, loss, loss, loss, then one more chance. With a 2R limit the day's
    // net result reaches -2R only after the fifth trade (a win offsets losses), so the sixth is
    // refused. Counting gross losses would have stopped after the third.
    TradingRules rules = new TradingRules(20, 2, 99, 0, ZoneId.of("UTC"), false);
    double[][] lose = {flat(1000), bar(1000, 1000, 880, 1000)};
    double[][] win = {flat(1000), bar(1000, 1210, 1000, 1000)};
    double[][][] script = {lose, win, lose, lose, lose, lose};
    double[][] rows = new double[script.length * 2 + 1][];
    for (int k = 0; k < script.length; k++) {
      rows[2 * k] = script[k][0];
      rows[2 * k + 1] = script[k][1];
    }
    rows[rows.length - 1] = flat(1000);
    byte[] signals = new byte[rows.length];
    for (int k = 0; k < script.length; k++) {
      signals[2 * k] = 1;
    }
    long morning = Instant.parse("2026-12-15T08:00:00Z").getEpochSecond();

    List<SimulatedTrade> trades =
        FastSimulator.run(TestBars.ofAt(morning, rows), signals, PLAN, FREE, rules, 0);

    assertThat(trades).extracting(SimulatedTrade::r).hasSize(5);
    // The live rule on the same day: $10,000, 1% risk ($100 = 1R), 2% daily loss ($200).
    java.math.BigDecimal limit = new java.math.BigDecimal("200.00");
    java.math.BigDecimal pnl = java.math.BigDecimal.ZERO;
    for (int k = 0; k < trades.size(); k++) {
      assertThat(ai.tradepilot.risk.discipline.DisciplineRules.lossLimitHit(pnl, limit))
          .as("live rule allows trade %d", k + 1)
          .isFalse();
      pnl = pnl.add(java.math.BigDecimal.valueOf(Math.round(trades.get(k).r() * 100)));
    }
    assertThat(ai.tradepilot.risk.discipline.DisciplineRules.lossLimitHit(pnl, limit))
        .as("live rule refuses trade 6")
        .isTrue();
  }

  @Test
  void stopsAtTheDailyTradeLimit() {
    TradingRules one = new TradingRules(1, 6, 5, 0, ZoneId.of("UTC"), false);
    double[][] rows = new double[8][];
    for (int i = 0; i < rows.length; i++) {
      rows[i] = i % 2 == 0 ? flat(1000) : bar(1000, 1300, 1000, 1000);
    }
    byte[] all = new byte[rows.length];
    java.util.Arrays.fill(all, (byte) 1);

    assertThat(FastSimulator.run(TestBars.of(rows), all, PLAN, FREE, one, 0)).hasSize(1);
  }

  @Test
  void aPlaybookSignalTradesWithItsOwnStrategysExitPlan() {
    ExitPlan wide = new ExitPlan(50, 300, 0, 10);
    Bars bars = TestBars.of(flat(1000), flat(1000), bar(1000, 1210, 990, 1200), flat(1200));
    byte[] signals = new byte[4];
    signals[0] = 2; // long, from the second strategy

    List<SimulatedTrade> trades =
        FastSimulator.run(bars, signals, new ExitPlan[] {PLAN, wide}, FREE, RULES, 0);

    // The second plan's target (1300) is not reached; its time stop is not hit either, so the
    // trade runs to the end of the data and its R uses the second plan's 50-point stop.
    assertThat(trades).hasSize(1);
    assertThat(trades.getFirst().reason()).isEqualTo(Exit.END_OF_DATA);
    assertThat(trades.getFirst().r()).isCloseTo(200 / 50.0, within(1e-9));
  }

  @Test
  void aSignalWithoutAnExitPlanIsRejected() {
    Bars bars = TestBars.of(flat(1000), flat(1000));
    byte[] signals = {-3, 0};

    assertThatThrownBy(
            () -> FastSimulator.run(bars, signals, new ExitPlan[] {PLAN}, FREE, RULES, 0))
        .isInstanceOf(IllegalArgumentException.class);
  }

  @Test
  void aTargetThatIsOnlyTouchedDoesNotFill() {
    CostModel through = new CostModel(0, 0, 0, 0, 0, 0, 1, FundingRates.NONE);
    // The target is 1200; the high touches it but never trades a point beyond.
    Bars bars = TestBars.of(flat(1000), flat(1000), bar(1000, 1200, 990, 1150), flat(1150));
    SimulatedTrade t = FastSimulator.run(bars, signal(4, 0), PLAN, through, RULES, 0).getFirst();

    assertThat(t.reason()).isEqualTo(Exit.END_OF_DATA);
    assertThat(t.exitPrice()).isEqualTo(1150);
  }

  @Test
  void theSpreadIsPaidOnBothMarketFillsAndCountsAsCost() {
    CostModel spread = new CostModel(0, 0, 0, 0, 4, 0, 0, FundingRates.NONE);
    Bars bars = TestBars.of(flat(1000), flat(1000), bar(1000, 1010, 850, 900));
    SimulatedTrade t = FastSimulator.run(bars, signal(3, 0), PLAN, spread, RULES, 0).getFirst();

    // Entry pays half the 4-point spread (1002); the stop at 902 fills 2 points worse.
    assertThat(t.entryPrice()).isEqualTo(1002);
    assertThat(t.exitPrice()).isEqualTo(902 - 2);
    assertThat(t.r()).isCloseTo(-1.02, within(1e-9));
    assertThat(t.costR()).isCloseTo(0.04, within(1e-9));
  }

  @Test
  void aStopSlipsMoreInAFastMarket() {
    CostModel fast = new CostModel(0, 0, 0, 0, 0, 0.1, 0, FundingRates.NONE);
    Bars bars = TestBars.of(flat(1000), flat(1000), bar(1000, 1010, 850, 900));
    double[] atr = {50, 50, 50};
    SimulatedTrade t =
        FastSimulator.run(bars, signal(3, 0), new ExitPlan[] {PLAN}, fast, RULES, 0, atr)
            .getFirst();

    assertThat(t.exitPrice()).isEqualTo(900 - 5);
    assertThat(t.r()).isCloseTo(-1.05, within(1e-9));
  }

  @Test
  void fundingIsChargedForEverySettlementTheTradeIsOpenOver() {
    // 0.1% per settlement on a 1000 entry is 1 point; 15-minute candles from midnight UTC, so a
    // trade entered at 00:15 and still open at 08:15 crosses the 08:00 settlement once.
    CostModel funded = new CostModel(0, 0, 0, 0, 0, 0, 0, FundingRates.flat(0.001, 8 * 3600));
    double[][] rows = new double[34][];
    java.util.Arrays.fill(rows, flat(1000));
    ExitPlan longHold = new ExitPlan(100, 200, 0, 100);
    SimulatedTrade t =
        FastSimulator.run(TestBars.of(rows), signal(34, 0), longHold, funded, RULES, 0).getFirst();

    assertThat(t.reason()).isEqualTo(Exit.END_OF_DATA);
    assertThat(t.r()).isCloseTo(-0.01, within(1e-9));
  }

  /** A long signal at {@code index} in a series of {@code size} candles. */
  private static byte[] signal(int size, int index) {
    byte[] s = new byte[size];
    s[index] = 1;
    return s;
  }
}
