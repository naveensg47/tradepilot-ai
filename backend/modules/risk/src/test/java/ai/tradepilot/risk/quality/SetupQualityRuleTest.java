package ai.tradepilot.risk.quality;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/** Grading setups for size (ADR-0064): A+ needs conviction 4+, score 75+ and the bigger trend. */
class SetupQualityRuleTest {

  private static final SetupQualitySettings S = SetupQualitySettings.defaults();

  @Test
  void strongSetupWithTheTrendIsAPlusAtFullSize() {
    SetupQuality q = SetupQualityRule.grade(4, 80, true, S);

    assertThat(q.grade()).isEqualTo(SetupGrade.A_PLUS);
    assertThat(q.riskShare()).isEqualByComparingTo("1");
    assertThat(q.why()).contains("A+").contains("full size");
  }

  @Test
  void anyMissingPieceMakesItAWeakerSetupAtHalfSizeWithEveryReason() {
    SetupQuality q = SetupQualityRule.grade(3, 70, false, S);

    assertThat(q.grade()).isEqualTo(SetupGrade.STANDARD);
    assertThat(q.riskShare()).isEqualByComparingTo("0.5");
    assertThat(q.why())
        .contains("conviction 3/5")
        .contains("score 70")
        .contains("1h/4h trend not with the trade")
        .contains("50% of the usual size");
  }

  @Test
  void unknownFactsNeverCountAsMet() {
    assertThat(SetupQualityRule.grade(5, null, true, S).grade()).isEqualTo(SetupGrade.STANDARD);
    assertThat(SetupQualityRule.grade(5, 90, null, S).why()).contains("bigger trend not read");
  }

  @Test
  void theTrendCanBeLeftOutOfTheGrade() {
    SetupQualitySettings noTrend =
        new SetupQualitySettings(true, 4, 75, false, new BigDecimal("0.5"));

    assertThat(SetupQualityRule.grade(4, 75, false, noTrend).grade()).isEqualTo(SetupGrade.A_PLUS);
  }

  @Test
  void switchedOffEveryTradeIsFullSize() {
    SetupQualitySettings off = new SetupQualitySettings(false, 4, 75, true, new BigDecimal("0.5"));

    assertThat(SetupQualityRule.grade(1, 10, false, off)).isEqualTo(SetupQuality.UNGRADED);
  }

  /** IR-08 / S00-N01: grading switched off must never claim an A+ grade, at any input. */
  @Test
  void switchedOffIsNeverReportedAsAPlus() {
    SetupQualitySettings off = new SetupQualitySettings(false, 4, 75, true, new BigDecimal("0.5"));

    SetupQuality strong = SetupQualityRule.grade(5, 100, true, off);
    SetupQuality weak = SetupQualityRule.grade(1, null, null, off);

    assertThat(strong.grade()).isEqualTo(SetupGrade.UNGRADED).isNotEqualTo(SetupGrade.A_PLUS);
    assertThat(weak.grade()).isEqualTo(SetupGrade.UNGRADED);
    assertThat(strong.riskShare()).isEqualByComparingTo("1");
    assertThat(strong.why()).doesNotContain("A+");
  }

  /** IR-08 / S00-N02: a configured weaker share is reported as that share, not as "half". */
  @Test
  void weakerSetupReportsTheConfiguredShareNotHalf() {
    SetupQualitySettings quarter =
        new SetupQualitySettings(true, 4, 75, true, new BigDecimal("0.25"));

    SetupQuality q = SetupQualityRule.grade(2, 50, false, quarter);

    assertThat(q.grade()).isEqualTo(SetupGrade.STANDARD);
    assertThat(q.riskShare()).isEqualByComparingTo("0.25");
    assertThat(q.why()).contains("25% of the usual size").doesNotContain("half");
    assertThat(SetupGrade.STANDARD.sizeWords()).doesNotContain("half");
  }

  @Test
  void aShareOutsideZeroToOneFallsBackToHalf() {
    assertThat(new SetupQualitySettings(true, 4, 75, true, new BigDecimal("2")).weakerShare())
        .isEqualByComparingTo("0.5");
  }
}
