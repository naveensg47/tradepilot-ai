package ai.tradepilot.signal.newsmove;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.TakerTrade;
import ai.tradepilot.context.calendar.EconomicEvent;
import ai.tradepilot.context.calendar.EventImpact;
import ai.tradepilot.context.impact.NewsKind;
import ai.tradepilot.signal.levels.TradeLevels;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Unit tests of {@link NewsMoveRule}. */
class NewsMoveRuleTest {

  private static final Instant RELEASE = Instant.parse("2027-01-13T13:30:00Z");
  private static final BigDecimal TICK = new BigDecimal("0.01");

  @Test
  void onlyTheTestedNewsCounts() {
    assertThat(NewsMoveRule.tested(event("Core CPI m/m"))).contains(NewsKind.CPI);
    assertThat(NewsMoveRule.tested(event("Non-Farm Employment Change"))).contains(NewsKind.JOBS);
    assertThat(NewsMoveRule.tested(event("Federal Funds Rate"))).contains(NewsKind.FOMC);
    assertThat(NewsMoveRule.tested(event("FOMC Press Conference"))).isEmpty();
    assertThat(NewsMoveRule.tested(event("PPI m/m"))).isEmpty();
    assertThat(NewsMoveRule.tested(event("Fed Chair Speaks"))).isEmpty();
  }

  @Test
  void thePriceBeforeIsTheLastTradeBeforeTheRelease() {
    List<TakerTrade> trades = List.of(trade(1, "4010"), trade(-3, "4001"), trade(-1, "4000"));
    assertThat(NewsMoveRule.priceBefore(trades, RELEASE)).contains(new BigDecimal("4000"));
    assertThat(NewsMoveRule.priceBefore(List.of(trade(0, "4010")), RELEASE)).isEmpty();
  }

  @Test
  void goesWithAMoveOfATenthOfAPercentOrMore() {
    assertThat(direction("4000", "4004")).isEqualTo(Direction.LONG);
    assertThat(direction("4000", "3996")).isEqualTo(Direction.SHORT);
    assertThat(direction("4000", "4003.9")).isNull();
  }

  @Test
  void stopAndTargetAreAsFarFromTheEntry() {
    TradeLevels up = NewsMoveRule.levels(Direction.LONG, new BigDecimal("4000"), TICK);
    assertThat(up.entry()).isEqualByComparingTo("4002");
    assertThat(up.stop()).isEqualByComparingTo("3969.98");
    assertThat(up.target3()).isEqualByComparingTo("4034.02");
    assertThat(up.rewardToRisk()).isEqualByComparingTo("1");

    TradeLevels down = NewsMoveRule.levels(Direction.SHORT, new BigDecimal("4000"), TICK);
    assertThat(down.entry()).isEqualByComparingTo("3998");
    assertThat(down.stop()).isEqualByComparingTo("4029.98");
    assertThat(down.target3()).isEqualByComparingTo("3966.02");
  }

  private static Direction direction(String before, String after) {
    return NewsMoveRule.direction(
            NewsMoveRule.movePct(new BigDecimal(before), new BigDecimal(after)))
        .orElse(null);
  }

  private static TakerTrade trade(int second, String price) {
    return new TakerTrade(
        "XAUTUSD",
        new BigDecimal(price),
        BigDecimal.ONE,
        TakerTrade.Side.BUY,
        RELEASE.plusSeconds(second));
  }

  private static EconomicEvent event(String title) {
    return new EconomicEvent(1L, title, RELEASE, EventImpact.HIGH, "FEED", null, RELEASE);
  }
}
