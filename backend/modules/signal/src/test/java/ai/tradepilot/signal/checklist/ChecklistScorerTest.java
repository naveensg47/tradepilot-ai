package ai.tradepilot.signal.checklist;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.regime.MarketRegime;
import ai.tradepilot.common.domain.DerivativesStats;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.signal.Fixtures;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Tests each checklist item and the score arithmetic (ADR-0020). */
class ChecklistScorerTest {

  private final ChecklistScorer scorer = new ChecklistScorer();

  @Test
  void everythingPassingScoresHundredWithNewsLeftOut() {
    Checklist c = scorer.score(longInputs("2.5", 4, stats("0.01", "5000"), "95000", null));

    assertThat(c.score()).isEqualTo(100);
    assertThat(status(c, ChecklistItem.NEWS)).isEqualTo(CheckStatus.NA);
    assertThat(c.line())
        .isEqualTo("Score 100 · trend ✓ R:R ✓ AI ✓ volume ✓ RSI ✓ funding ✓ OI ✓ event ✓ news n/a");
  }

  @Test
  void rewardToRiskBetweenOneAndAHalfAndTwoCountsHalf() {
    Checklist c = scorer.score(longInputs("1.7", 4, stats("0.01", "5000"), "95000", null));

    assertThat(status(c, ChecklistItem.REWARD_TO_RISK)).isEqualTo(CheckStatus.PARTIAL);
    // 100 applicable points, 7.5 of the 15 lost: floor(92.5) = 92.
    assertThat(c.score()).isEqualTo(92);
  }

  @Test
  void missingDerivativesDropOutInsteadOfFailing() {
    Checklist c = scorer.score(longInputs("2.5", 3, null, "95000", null));

    assertThat(status(c, ChecklistItem.FUNDING)).isEqualTo(CheckStatus.NA);
    assertThat(status(c, ChecklistItem.OPEN_INTEREST)).isEqualTo(CheckStatus.NA);
    // Applicable 80 (no funding, OI, news); AI fails 15: floor(65 / 80 x 100) = 81.
    assertThat(c.score()).isEqualTo(81);
  }

  @Test
  void crowdedFundingFailsUnlessItPaysOurSide() {
    assertThat(
            status(
                scorer.score(longInputs("2.5", 4, stats("0.05", "1"), "95000", null)),
                ChecklistItem.FUNDING))
        .isEqualTo(CheckStatus.FAIL);
    assertThat(
            status(
                scorer.score(longInputs("2.5", 4, stats("-0.05", "1"), "95000", null)),
                ChecklistItem.FUNDING))
        .isEqualTo(CheckStatus.PASS);
  }

  @Test
  void openInterestNeedsPriceMovingOurWay() {
    Checklist falling = scorer.score(longInputs("2.5", 4, stats("0.01", "5000"), "97000", null));

    assertThat(status(falling, ChecklistItem.OPEN_INTEREST)).isEqualTo(CheckStatus.FAIL);
  }

  @Test
  void anOpenInterestChangeOfZeroIsUnmeasuredAndLeftOut() {
    Checklist c = scorer.score(longInputs("1.7", 3, stats("0.01", "0.0000"), "95000", null));

    assertThat(status(c, ChecklistItem.OPEN_INTEREST)).isEqualTo(CheckStatus.NA);
    // Applicable 90 (no OI, news); 7.5 lost on R:R and 15 on the AI: floor(67.5 / 90 x 100) = 75.
    assertThat(c.score()).isEqualTo(75);
  }

  @Test
  void counterTrendAndUpcomingEventFail() {
    ChecklistInputs in =
        new ChecklistInputs(
            Direction.SHORT,
            MarketRegime.TRENDING_UP,
            new BigDecimal("2.5"),
            4,
            Fixtures.snapshot(97000),
            null,
            new BigDecimal("96000"),
            null,
            "US CPI");

    Checklist c = scorer.score(in);

    assertThat(status(c, ChecklistItem.TREND)).isEqualTo(CheckStatus.FAIL);
    assertThat(status(c, ChecklistItem.EVENT_CLEAR)).isEqualTo(CheckStatus.FAIL);
  }

  @Test
  void scoreOfNothingApplicableIsZero() {
    assertThat(
            ChecklistScorer.scoreOf(
                List.of(new ChecklistEntry(ChecklistItem.NEWS, CheckStatus.NA, "n/a"))))
        .isZero();
  }

  /** A long in a rising market from 96,000 (RSI 58, volume 130% of normal). */
  private static ChecklistInputs longInputs(
      String rr, int conviction, DerivativesStats stats, String closeBefore, String event) {
    return new ChecklistInputs(
        Direction.LONG,
        MarketRegime.TRENDING_UP,
        new BigDecimal(rr),
        conviction,
        Fixtures.snapshot(97000),
        stats,
        new BigDecimal("96000"),
        new BigDecimal(closeBefore),
        event);
  }

  /** Derivatives statistics with the given funding and 6-hour OI change. */
  private static DerivativesStats stats(String funding, String oiChange) {
    return new DerivativesStats(
        "BTCUSD",
        new BigDecimal(funding),
        BigDecimal.TEN,
        BigDecimal.TEN,
        new BigDecimal(oiChange),
        new BigDecimal("96000"),
        Instant.parse("2026-12-07T10:00:00Z"));
  }

  /** Status of one item. */
  private static CheckStatus status(Checklist c, ChecklistItem item) {
    return c.items().stream().filter(e -> e.item() == item).findFirst().orElseThrow().status();
  }
}
