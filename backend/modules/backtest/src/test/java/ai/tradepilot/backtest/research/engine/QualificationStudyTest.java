package ai.tradepilot.backtest.research.engine;

import static ai.tradepilot.backtest.research.engine.QualificationStudy.*;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class QualificationStudyTest {
  @Test
  void rankOnlyQualifiedByStressedMeanWithStableTies() {
    var a = new Score(30, .1, 30, .05);
    assertThat(choose(Candidate.PULL, a, Candidate.BREAK, new Score(31, .09, 30, .06)))
        .isEqualTo(Candidate.BREAK);
    assertThat(choose(Candidate.PULL, a, Candidate.BREAK, a)).isEqualTo(Candidate.PULL);
    assertThat(
            choose(
                Candidate.PULL,
                new Score(29, .5, 32, .4),
                Candidate.BREAK,
                new Score(31, .2, 30, 0)))
        .isEqualTo(Candidate.NONE);
  }

  @Test
  void confirmationCannotSubstituteRunnerUp() {
    assertThat(confirm(Candidate.SWEEP, new Score(15, .1, 15, .01))).isEqualTo(Candidate.SWEEP);
    for (var bad :
        java.util.List.of(
            new Score(20, .1, 14, .1),
            new Score(20, -.1, 20, .2),
            new Score(20, .2, 20, Double.NaN)))
      assertThat(confirm(Candidate.SWEEP, bad)).isEqualTo(Candidate.NONE);
  }
}
