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
