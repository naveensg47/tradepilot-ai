package ai.tradepilot.indexes;

import static ai.tradepilot.indexes.Fixtures.FRIDAY;
import static ai.tradepilot.indexes.Fixtures.bar;
import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.indexes.IndexSuggestion.State;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** Tests how a suggestion is followed on paper, day by day. */
class IndexSuggestionTest {

  private static final LocalDate MONDAY = FRIDAY.plusDays(3);

  @Test
  void startsAtTheNextOpenAndNotOnItsOwnDay() {
    IndexSuggestion s = waiting(Side.BUY);
    assertThat(s.after(bar(FRIDAY, "1", "9", "1", "5"), Fixtures.settings())).isEqualTo(s);

    IndexSuggestion started = day(s, MONDAY, "25200", "25300", "25100", "25250");
    assertThat(started.state()).isEqualTo(State.RUNNING);
    assertThat(started.entry()).isEqualByComparingTo("25200");
    assertThat(started.stop()).isEqualByComparingTo("25000");
    assertThat(started.target()).isEqualByComparingTo("25600");
  }

  @Test
  void aSellIsTheMirrorImage() {
    IndexSuggestion ended = day(waiting(Side.SELL), MONDAY, "25000", "25100", "24600", "24700");
    assertThat(ended.state()).isEqualTo(State.TARGET);
    assertThat(ended.exit()).isEqualByComparingTo("24600");
    // Same-day trade: 0.08% of 25,000 is 20 points.
    assertThat(ended.netPoints()).isEqualByComparingTo("380");
  }

  @Test
  void theStopCountsWhenOneDayReachesBoth() {
    IndexSuggestion ended = day(waiting(Side.BUY), MONDAY, "25200", "25700", "24900", "25600");
    assertThat(ended.state()).isEqualTo(State.STOPPED);
    assertThat(ended.exit()).isEqualByComparingTo("25000");
  }

  @Test
  void aGapBeyondTheStopEndsAtTheWorseOpenAndHoldingCostsABuyPremium() {
    IndexSuggestion running = day(waiting(Side.BUY), MONDAY, "25000", "25100", "24900", "25000");
    IndexSuggestion ended = day(running, MONDAY.plusDays(10), "24500", "24600", "24400", "24450");
    assertThat(ended.exit()).isEqualByComparingTo("24500");
    // 25,000 x (0.08% + 5% x 10 / 365) = 54.25 points.
    assertThat(ended.costPoints()).isEqualByComparingTo("54.25");
    assertThat(ended.netPoints()).isEqualByComparingTo("-554.25");
  }

  @Test
  void anEndedSuggestionNeverChanges() {
    IndexSuggestion ended = day(waiting(Side.BUY), MONDAY, "25200", "25200", "24900", "25000");
    assertThat(day(ended, MONDAY.plusDays(1), "30000", "30000", "30000", "30000")).isEqualTo(ended);
  }

  /** Applies one day. */
  private static IndexSuggestion day(
      IndexSuggestion s, LocalDate day, String open, String high, String low, String close) {
    return s.after(bar(day, open, high, low, close), Fixtures.settings());
  }

  /** A suggestion of Friday with a 200 point stop and a 400 point target. */
  private static IndexSuggestion waiting(Side side) {
    return new IndexSuggestion(
        1L,
        "NIFTY50",
        FRIDAY,
        side,
        State.WAITING,
        new BigDecimal("200"),
        new BigDecimal("400"),
        65,
        null,
        null,
        null,
        null,
        null,
        Instant.EPOCH);
  }
}
