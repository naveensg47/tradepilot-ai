package ai.tradepilot.indexes;

import static ai.tradepilot.indexes.Fixtures.FRIDAY;
import static ai.tradepilot.indexes.Fixtures.bar;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;

/** Tests the rule on simple price histories. */
class IndexRuleTest {

  private final IndexRule rule = new IndexRule(Fixtures.settings());

  @Test
  void buysACloseAboveTheFiveDayHighAndSellsOneBelowTheLow() {
    assertThat(rule.signal(after("25000", "25200", "25000", "25150"))).contains(Side.BUY);
    assertThat(rule.signal(after("25000", "25000", "24800", "24850"))).contains(Side.SELL);
  }

  @Test
  void touchingThePriceIsNotEnough() {
    assertThat(rule.signal(after("25000", "25300", "24700", "25100"))).isEmpty();
  }

  @Test
  void doesNotBuyBelowTheLongerAverage() {
    List<DayBar> days = Fixtures.quietBefore(FRIDAY);
    // The last five days traded far below the 50-day average; a close above them is still below it.
    for (int i = days.size() - 5; i < days.size(); i++) {
      days.set(i, bar(days.get(i).day(), "24000", "24100", "23900", "24000"));
    }
    days.add(bar(FRIDAY, "24000", "24300", "24000", "24200"));
    assertThat(rule.signal(days)).isEmpty();
  }

  @Test
  void theStopIsTheUsualDaysMoveWithGaps() {
    // 13 days of 200 points; the last one gapped up from 25,000 to a high of 25,480: 480 points.
    List<DayBar> days = after("25400", "25480", "25380", "25450");
    assertThat(rule.stopPoints(days)).isEqualByComparingTo("220.00");
  }

  @Test
  void needsEnoughDays() {
    List<DayBar> days = after("25000", "25200", "25000", "25150");
    assertThat(rule.signal(days.subList(days.size() - 50, days.size()))).isEmpty();
  }

  /** A quiet history followed by one day. */
  private static List<DayBar> after(String open, String high, String low, String close) {
    List<DayBar> days = Fixtures.quietBefore(FRIDAY);
    days.add(bar(FRIDAY, open, high, low, close));
    return days;
  }
}
