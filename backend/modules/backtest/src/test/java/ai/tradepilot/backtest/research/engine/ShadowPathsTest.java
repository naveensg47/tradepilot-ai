package ai.tradepilot.backtest.research.engine;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class ShadowPathsTest {
  private final ExitPlan plan = new ExitPlan(8, 10, 0, 12);

  @Test
  void requiresReclaimOnEitherSide() {
    assertThat(ShadowPaths.retry(100, 103, 99, 102, 1, plan)).isTrue();
    assertThat(ShadowPaths.retry(100, 101, 97, 98, -1, plan)).isTrue();
    assertThat(ShadowPaths.retry(100, 103, 100, 102, 1, plan)).isFalse();
    assertThat(ShadowPaths.retry(100, 103, 99, 100, -1, plan)).isFalse();
    assertThat(ShadowPaths.retry(100, 103, 99, 103, 1, plan)).isFalse();
  }

  @Test
  void vetoesTouchesEvenWhenCloseRecovers() {
    assertThat(ShadowPaths.retry(100, 110, 99, 101, 1, plan)).isFalse();
    assertThat(ShadowPaths.retry(100, 102, 92, 101, 1, plan)).isFalse();
    assertThat(ShadowPaths.retry(100, 108, 98, 99, -1, plan)).isFalse();
    assertThat(ShadowPaths.retry(100, 102, 90, 99, -1, plan)).isFalse();
  }
}
