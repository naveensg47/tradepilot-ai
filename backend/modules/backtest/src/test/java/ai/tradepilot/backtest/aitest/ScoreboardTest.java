package ai.tradepilot.backtest.aitest;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import ai.tradepilot.analysis.pasttest.InstructionVersion;
import ai.tradepilot.backtest.aitest.Scoreboard.Scored;
import ai.tradepilot.backtest.aitest.Scoreboard.Verdict;
import ai.tradepilot.common.domain.Direction;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** The scoreboard claims an edge only when luck is a very unlikely reason (ADR-0137). */
class ScoreboardTest {

  private static final InstructionVersion LIVE =
      new InstructionVersion("live", "Live", "", true, false);
  private static final InstructionVersion NEW =
      new InstructionVersion("new", "New", "", false, false);
  private static final List<InstructionVersion> BOTH = List.of(LIVE, NEW);

  @Test
  void nothingIsSaidWithoutEnoughAnswers() {
    Scoreboard none = Scoreboard.of(BOTH, List.of(), List.of());
    assertThat(none.versions()).hasSize(2);
    assertThat(none.versions().getFirst().forecasts().verdict()).isEqualTo(Verdict.TOO_FEW);
    assertThat(none.comparisons().getFirst().verdict()).isEqualTo(Verdict.TOO_FEW);

    // 20 right out of 20 still is too few.
    List<Scored> few = new ArrayList<>();
    for (int i = 0; i < 20; i++) {
      few.add(scored(i, "live", i % 2 == 0 ? 70 : 30, i % 2 == 0));
    }
    assertThat(Scoreboard.of(BOTH, few, List.of()).versions().getFirst().forecasts().verdict())
        .isEqualTo(Verdict.TOO_FEW);
  }

  @Test
  void alwaysSayingUpInARisingMarketIsNotSkill() {
    List<Scored> up = new ArrayList<>();
    for (int i = 0; i < 300; i++) {
      up.add(scored(i, "live", 60, i % 10 < 7));
    }

    Scoreboard.Forecasts f = Scoreboard.of(BOTH, up, List.of()).versions().getFirst().forecasts();

    assertThat(f.rightPct()).isCloseTo(70, within(0.01));
    assertThat(f.chancePct()).isCloseTo(70, within(0.01));
    assertThat(f.verdict()).isEqualTo(Verdict.NOT_PROVEN);
  }

  @Test
  void aRealEdgeIsFoundAndGuessingIsNot() {
    int found = 0;
    int fooled = 0;
    for (int seed = 0; seed < 200; seed++) {
      found += verdict(seed, 0.65) == Verdict.BETTER ? 1 : 0;
      fooled += verdict(seed, 0.5) == Verdict.NOT_PROVEN ? 0 : 1;
    }

    // 400 forecasts show a lead of 8.6 points four times in five; 15 points almost always.
    assertThat(found).isGreaterThan(195);
    assertThat(fooled).isLessThanOrEqualTo(6);
  }

  @Test
  void versionsAreComparedOnTheSameMoments() {
    List<Scored> all = new ArrayList<>();
    for (int i = 0; i < 100; i++) {
      boolean up = i % 2 == 0;
      all.add(scored(i, "live", i % 4 < 2 ? 60 : 40, up)); // right half the time
      all.add(scored(i, "new", up ? 60 : 40, up)); // always right
    }
    all.add(scored(500, "new", 40, true)); // no live answer for this moment

    Scoreboard.Comparison c = Scoreboard.of(BOTH, all, List.of()).comparisons().getFirst();

    assertThat(c.moments()).isEqualTo(100);
    assertThat(c.rightLeadPct()).isCloseTo(50, within(0.01));
    assertThat(c.verdict()).isEqualTo(Verdict.BETTER);
  }

  @Test
  void tradesAreJudgedAgainstRandomEntriesPerRead() {
    List<Scored> all = new ArrayList<>();
    for (int i = 0; i < 60; i++) {
      // Won half, like the random entries: a win pays 1, a loss costs 1, luck gives 0.
      double r = i % 2 == 0 ? 1 : -1;
      ReadScore score = new ReadScore(50, 0.1, List.of(trade(r), trade(r)), 0, 0);
      all.add(new Scored("m" + i, "live", score));
    }

    Scoreboard.Trades t = Scoreboard.of(BOTH, all, List.of()).versions().getFirst().trades();

    assertThat(t.reads()).isEqualTo(60);
    assertThat(t.trades()).isEqualTo(120);
    assertThat(t.wonPct()).isEqualTo(50);
    assertThat(t.verdict()).isEqualTo(Verdict.NOT_PROVEN);
    // Two trades of one read are one piece of evidence: the error is that of 60, not 120.
    assertThat(t.marginR()).isCloseTo(2.6 / Math.sqrt(59), within(0.001));
  }

  private static Verdict verdict(long seed, double skill) {
    Random random = new Random(seed);
    List<Scored> all = new ArrayList<>();
    for (int i = 0; i < 400; i++) {
      boolean up = random.nextBoolean();
      boolean right = random.nextDouble() < skill;
      all.add(scored(i, "live", up == right ? 60 : 40, up));
    }
    return Scoreboard.of(BOTH, all, List.of()).versions().getFirst().forecasts().verdict();
  }

  private static Scored scored(int moment, String version, int chance, boolean up) {
    return new Scored(
        "m" + moment, version, new ReadScore(chance, up ? 0.5 : -0.5, List.of(), 0, 0));
  }

  private static TradeScore trade(double r) {
    return new TradeScore(
        Direction.LONG, false, Instant.EPOCH, 100, 90, 110, r > 0 ? "TARGET" : "STOP", r, 0, 0.5);
  }

  @Test
  void theVetoIsJudgedByWhatTheRejectedTradesWouldHaveMade() {
    List<SignalScore> signals = new ArrayList<>();
    for (int i = 0; i < 60; i++) {
      signals.add(new SignalScore(i % 3 == 0, i % 2 == 0 ? 1.5 : -1));
    }
    Scoreboard.Veto same = Scoreboard.of(BOTH, List.of(), signals).veto();
    assertThat(same.agreed()).isEqualTo(20);
    assertThat(same.rejected()).isEqualTo(40);
    assertThat(same.allR()).isCloseTo(0.25, within(1e-9));
    assertThat(same.verdict()).isEqualTo(Scoreboard.Verdict.NOT_PROVEN);

    List<SignalScore> good = new ArrayList<>();
    for (int i = 0; i < 60; i++) {
      good.add(new SignalScore(i < 30, (i < 30) == (i % 10 != 0) ? 1.5 : -1));
    }
    assertThat(Scoreboard.of(BOTH, List.of(), good).veto().verdict())
        .isEqualTo(Scoreboard.Verdict.BETTER);
    assertThat(Scoreboard.of(BOTH, List.of(), good.subList(0, 35)).veto().verdict())
        .isEqualTo(Scoreboard.Verdict.TOO_FEW);
    assertThat(Scoreboard.of(BOTH, List.of(), List.of()).veto().verdict())
        .isEqualTo(Scoreboard.Verdict.TOO_FEW);
  }
}
