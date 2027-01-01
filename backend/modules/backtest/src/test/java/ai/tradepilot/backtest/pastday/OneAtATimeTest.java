package ai.tradepilot.backtest.pastday;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Strategies share one market, and a market holds one trade (ADR-0200). */
class OneAtATimeTest {

  private static final Instant T = Instant.parse("2026-12-30T05:00:00Z");

  @Test
  void theFirstTradeWinsAndTheLongerTypeOnATie() {
    DayTrade scalp = trade("SCALP", 0, 30);
    DayTrade swing = trade("SWING", 0, 60);
    DayTrade during = trade("INTRADAY", 50, 90);
    DayTrade after = trade("SCALP", 60, null);
    DayTrade tooLate = trade("INTRADAY", 900, 950);

    DayResult result = OneAtATime.pick(List.of(tooLate, scalp, after, during, swing), List.of());

    assertThat(result.trades()).containsExactly(swing, after);
    assertThat(result.missed())
        .extracting(DayResult.Missed::what)
        .containsExactly("Rule, scalp buy", "Rule, intraday buy", "Rule, intraday buy");
  }

  private static DayTrade trade(String type, int from, Integer to) {
    return new DayTrade(
        type,
        "Rule",
        "BUY",
        "",
        T.plusSeconds(from * 60L),
        100,
        90.0,
        110.0,
        to == null ? null : T.plusSeconds(to * 60L),
        110.0,
        to == null ? "OPEN" : "TARGET",
        BigDecimal.TEN,
        BigDecimal.TEN);
  }
}
