package ai.tradepilot.analysis.judge.claude;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.judge.AiCallInfo;
import ai.tradepilot.analysis.judge.AiSpendHistory;
import ai.tradepilot.analysis.judge.AiSpendHistory.AiUsage;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;

/** Unit tests for the daily dollar cap on Claude. */
class DailyAiBudgetTest {

  private final AtomicReference<Instant> now =
      new AtomicReference<>(Instant.parse("2026-12-09T10:00:00Z"));
  private final Clock clock =
      new Clock() {
        @Override
        public ZoneId getZone() {
          return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(ZoneId zone) {
          return this;
        }

        @Override
        public Instant instant() {
          return now.get();
        }
      };

  @Test
  void stopsBeforeTheNextCallWouldPassTheCap() {
    // $1 cap; each call: 2,500 in x $4/M + 1,500 out x $20/M = $0.04.
    DailyAiBudget budget = budget("1", 300, since -> AiUsage.NONE);

    int allowed = 0;
    while (budget.tryReserve().isEmpty()) {
      budget.settle(new AiCallInfo("claude-opus-5-5", 2_500, 1_500, 900));
      allowed++;
    }

    assertThat(allowed).isEqualTo(25);
    assertThat(budget.status().spentDollars()).isEqualByComparingTo("1.00");
    assertThat(budget.tryReserve()).get().asString().contains("budget of $1 used up");
  }

  @Test
  void aRestartKeepsWhatWasAlreadySpentToday() {
    AiSpendHistory history = since -> new AiUsage(100, 250_000, 150_000);

    AiBudgetStatus status = budget("5", 300, history).status();

    assertThat(status.spentDollars()).isEqualByComparingTo("4.00");
    assertThat(status.calls()).isEqualTo(100);
    assertThat(status.costPerCall()).isEqualByComparingTo("0.04");
  }

  @Test
  void testsOnPastMarketsCountInTheCapButNotInTheCostOfARead() {
    AtomicReference<BigDecimal> tests = new AtomicReference<>(BigDecimal.ZERO);
    AiSpendHistory history =
        new AiSpendHistory() {
          @Override
          public AiUsage usedSince(Instant since) {
            return AiUsage.NONE;
          }

          @Override
          public BigDecimal pastTestDollarsSince(Instant since) {
            if (tests.get() == null) {
              throw new IllegalStateException("store down");
            }
            return tests.get();
          }
        };
    DailyAiBudget budget = budget("5", 300, history);
    BigDecimal readCost = budget.status().readCost();
    assertThat(budget.tryReserve()).isEmpty();

    tests.set(new BigDecimal("4.99"));
    assertThat(budget.status().spentDollars()).isEqualByComparingTo("4.99");
    assertThat(budget.status().readCost()).isEqualByComparingTo(readCost);
    assertThat(budget.tryReserve()).isPresent();

    tests.set(null); // the last known amount is kept
    assertThat(budget.status().spentDollars()).isEqualByComparingTo("4.99");
  }

  @Test
  void aNewUtcDayStartsAgainAndFailedCallsCostNothing() {
    DailyAiBudget budget = budget("0.05", 300, since -> AiUsage.NONE);
    assertThat(budget.tryReserve()).isEmpty();
    budget.settle(new AiCallInfo("claude-opus-5-5", 0, 0, 30_000));
    assertThat(budget.status().spentDollars()).isEqualByComparingTo("0");

    assertThat(budget.tryReserve()).isEmpty();
    budget.settle(new AiCallInfo("claude-opus-5-5", 2_500, 1_500, 900));
    assertThat(budget.tryReserve()).isPresent();

    now.set(now.get().plus(Duration.ofDays(1)));
    assertThat(budget.tryReserve()).isEmpty();
  }

  @Test
  void theCallCapStillGuardsAgainstRunawayLoops() {
    DailyAiBudget budget = budget("100", 2, since -> AiUsage.NONE);
    for (int i = 0; i < 2; i++) {
      assertThat(budget.tryReserve()).isEmpty();
      budget.settle(new AiCallInfo("m", 10, 10, 1));
    }

    assertThat(budget.tryReserve()).get().asString().contains("2 AI calls");
  }

  @Test
  void theStrongerModelIsPricedAtItsRatesAndKeptToItsShare() {
    // $5 cap, 40% share = $2; a stronger call: 10,000 in x $8/M + 3,000 out x $40/M = $0.20.
    DailyAiBudget budget = strongBudget(since -> AiUsage.NONE);

    int strongCalls = 0;
    while (budget.tryReserveStrong()) {
      budget.settle(new AiCallInfo("claude-fable-5-2", 10_000, 3_000, 9000), true);
      strongCalls++;
    }

    assertThat(strongCalls).isEqualTo(10);
    assertThat(budget.status().spentDollars()).isEqualByComparingTo("2.00");
    assertThat(budget.tryReserve()).as("routine reads keep the rest").isEmpty();
  }

  @Test
  void aRestartRemembersTheStrongerModelsShare() {
    AiSpendHistory history =
        new AiSpendHistory() {
          @Override
          public AiUsage usedSince(Instant since) {
            return new AiUsage(12, 112_500, 37_500);
          }

          @Override
          public AiUsage usedSinceByModel(Instant since, String model) {
            return new AiUsage(10, 100_000, 30_000);
          }
        };

    DailyAiBudget budget = strongBudget(history);

    // Stronger: 100k x 8 + 30k x 40 = $2.00; usual: 12.5k x 4 + 7.5k x 20 = $0.20.
    assertThat(budget.status().spentDollars()).isEqualByComparingTo("2.20");
    assertThat(budget.tryReserveStrong()).isFalse();
    assertThat(budget.tryReserve()).isEmpty();
  }

  @Test
  void theExpectedReadCostIgnoresTheStrongerModelAndOneDearFirstCall() {
    DailyAiBudget budget = strongBudget(since -> AiUsage.NONE);
    BigDecimal before = budget.status().readCost();
    assertThat(budget.tryReserveStrong()).isTrue();
    budget.settle(new AiCallInfo("claude-fable-5-2", 14_000, 3_000, 9000), true);
    assertThat(budget.status().readCost()).isEqualByComparingTo(before);

    // One usual call at $0.12 (it wrote the cache) moves the estimate by an eleventh of the gap.
    assertThat(budget.tryReserve()).isEmpty();
    budget.settle(new AiCallInfo("claude-opus-5-5", 25_000, 1_000, 9000));
    assertThat(budget.status().readCost()).isLessThan(before.add(new BigDecimal("0.01")));
  }

  private DailyAiBudget strongBudget(AiSpendHistory history) {
    ClaudeSettings settings =
        new ClaudeSettings(
            "",
            "claude-opus-5-5",
            "medium",
            8000,
            Duration.ofSeconds(30),
            300,
            new BigDecimal("5"),
            new BigDecimal("4"),
            new BigDecimal("20"),
            new BigDecimal("0.05"));
    StrongModelSettings strong =
        new StrongModelSettings(
            true,
            "claude-fable-5-2",
            "high",
            16000,
            Duration.ofSeconds(180),
            new BigDecimal("8"),
            new BigDecimal("40"),
            new BigDecimal("0.15"),
            new BigDecimal("0.4"),
            Duration.ofMinutes(30),
            1.5);
    return new DailyAiBudget(settings, strong, history, clock);
  }

  private DailyAiBudget budget(String dollars, int calls, AiSpendHistory history) {
    ClaudeSettings settings =
        new ClaudeSettings(
            "",
            "claude-opus-5-5",
            "medium",
            8000,
            Duration.ofSeconds(30),
            calls,
            new BigDecimal(dollars),
            new BigDecimal("4"),
            new BigDecimal("20"),
            new BigDecimal("0.05"));
    return new DailyAiBudget(settings, history, clock);
  }
}
