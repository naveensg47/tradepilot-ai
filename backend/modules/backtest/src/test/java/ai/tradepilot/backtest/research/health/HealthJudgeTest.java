package ai.tradepilot.backtest.research.health;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.backtest.research.engine.SliceStats;
import org.junit.jupiter.api.Test;

/** Quiet, healthy, weakening and broken, from fresh replay numbers. */
class HealthJudgeTest {

  /** Numbers with the fields the judge reads. */
  private static SliceStats stats(int trades, double avgR, double drawdownR) {
    return new SliceStats(trades, 0, 0, trades * avgR, avgR, null, drawdownR, 0, 0, 0);
  }

  @Test
  void tooFewTradesIsQuiet() {
    var j = HealthJudge.judge(stats(1, -1, 1), stats(5, -0.5, 3), 0.3, 6.0, 8);

    assertThat(j.status()).isEqualTo(HealthStatus.QUIET);
  }

  @Test
  void stillMakingMoneyIsHealthy() {
    var j = HealthJudge.judge(stats(4, 0.2, 1), stats(12, 0.25, 3), 0.3, 6.0, 8);

    assertThat(j.status()).isEqualTo(HealthStatus.HEALTHY);
    assertThat(j.reason()).contains("12 trades in 90 days").contains("+0.30R");
  }

  @Test
  void flatIsWeakening() {
    var j = HealthJudge.judge(stats(4, 0.1, 1), stats(12, -0.05, 3), 0.3, 6.0, 8);

    assertThat(j.status()).isEqualTo(HealthStatus.WEAKENING);
  }

  @Test
  void aLosingMonthWhileFarBelowThePromiseIsWeakening() {
    var j = HealthJudge.judge(stats(5, -0.3, 2), stats(15, 0.1, 3), 0.4, 6.0, 8);

    assertThat(j.status()).isEqualTo(HealthStatus.WEAKENING);
  }

  @Test
  void fallingDeeperThanTheSearchSaidIsLikelyIsBroken() {
    var j = HealthJudge.judge(stats(5, -0.3, 2), stats(15, -0.1, 7.5), 0.3, 6.0, 8);

    assertThat(j.status()).isEqualTo(HealthStatus.BROKEN);
    assertThat(j.reason()).contains("deeper than the 6.0R");
  }

  @Test
  void losingClearlyIsBrokenEvenWithoutAnExpectedDrawdown() {
    var j = HealthJudge.judge(stats(5, -0.3, 2), stats(15, -0.3, 5), null, null, 8);

    assertThat(j.status()).isEqualTo(HealthStatus.BROKEN);
  }

  @Test
  void theWorseStatusWins() {
    assertThat(HealthStatus.HEALTHY.worse(HealthStatus.BROKEN)).isEqualTo(HealthStatus.BROKEN);
    assertThat(HealthStatus.WEAKENING.worse(HealthStatus.QUIET)).isEqualTo(HealthStatus.WEAKENING);
  }
}
