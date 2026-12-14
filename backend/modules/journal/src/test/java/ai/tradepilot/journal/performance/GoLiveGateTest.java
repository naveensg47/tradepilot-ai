package ai.tradepilot.journal.performance;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.journal.performance.GoLiveReadiness.Check;
import ai.tradepilot.journal.performance.GoLiveReadiness.Result;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.Test;

/** The go-live thresholds, one at a time. */
class GoLiveGateTest {

  private static final GoLiveProperties SETTINGS =
      new GoLiveProperties(Duration.ofDays(28), 50, 10, Duration.ofDays(14));
  private static final Instant NOW = Instant.parse("2027-01-31T00:00:00Z");
  private static final DisciplineRecord CLEAN = new DisciplineRecord(5, 0, 2, 0);

  @Test
  void readyWhenEveryMeasuredCheckPasses() {
    GoLiveReadiness r = evaluate(profitable(60), CLEAN, NOW.minus(Duration.ofDays(30)));

    assertThat(r.ready()).isTrue();
    assertThat(results(r))
        .containsEntry("TIME", Result.PASS)
        .containsEntry("SAMPLE", Result.PASS)
        .containsEntry("EXPECTANCY", Result.PASS)
        .containsEntry("DRAWDOWN", Result.PASS)
        .containsEntry("DISCIPLINE", Result.PASS)
        .containsEntry("OPERATIONS", Result.PASS)
        .containsEntry("BACKTEST", Result.NOT_MEASURED);
  }

  @Test
  void eachShortfallBlocksOnItsOwn() {
    Instant longAgo = NOW.minus(Duration.ofDays(40));
    assertThat(results(evaluate(profitable(60), CLEAN, NOW.minus(Duration.ofDays(10)))))
        .containsEntry("TIME", Result.NOT_YET);
    assertThat(results(evaluate(profitable(20), CLEAN, longAgo)))
        .containsEntry("SAMPLE", Result.NOT_YET);
    assertThat(results(evaluate(losing(60), CLEAN, longAgo)))
        .containsEntry("EXPECTANCY", Result.NOT_YET)
        .containsEntry("DRAWDOWN", Result.NOT_YET);
    assertThat(results(evaluate(profitable(60), new DisciplineRecord(0, 1, 0, 0), longAgo)))
        .containsEntry("DISCIPLINE", Result.NOT_YET);
    assertThat(results(evaluate(profitable(60), new DisciplineRecord(0, 0, 0, 2), longAgo)))
        .containsEntry("OPERATIONS", Result.NOT_YET);
    assertThat(evaluate(profitable(20), CLEAN, longAgo).ready()).isFalse();
  }

  @Test
  void explainsTheNumbers() {
    GoLiveReadiness r = evaluate(profitable(12), CLEAN, NOW.minus(Duration.ofDays(3)));
    Map<String, String> details =
        r.checks().stream().collect(Collectors.toMap(Check::key, Check::detail));
    assertThat(details.get("TIME")).isEqualTo("3 of 28 days on the testnet");
    assertThat(details.get("SAMPLE")).isEqualTo("12 of 50 closed trades");
    assertThat(details.get("EXPECTANCY")).startsWith("Average result per trade +$");
  }

  private static GoLiveReadiness evaluate(
      List<ClosedTrade> trades, DisciplineRecord discipline, Instant since) {
    PerformanceReport report = PerformanceCalculator.compute(null, trades, discipline);
    return GoLiveGate.evaluate(report, report, since, SETTINGS, NOW);
  }

  /** Alternating +3 and -1 on a 1000 balance: positive expectancy, tiny drawdown. */
  private static List<ClosedTrade> profitable(int n) {
    List<ClosedTrade> out = new ArrayList<>();
    for (int i = 1; i <= n; i++) {
      out.add(PerformanceCalculatorTest.trade(i, "BTCUSD", i % 2 == 0 ? "-1" : "3"));
    }
    return out;
  }

  /** Steady -5 losses: negative expectancy and a drawdown past 10%. */
  private static List<ClosedTrade> losing(int n) {
    List<ClosedTrade> out = new ArrayList<>();
    for (int i = 1; i <= n; i++) {
      out.add(PerformanceCalculatorTest.trade(i, "BTCUSD", "-5"));
    }
    return out;
  }

  private static Map<String, Result> results(GoLiveReadiness r) {
    return r.checks().stream().collect(Collectors.toMap(Check::key, Check::result));
  }
}
