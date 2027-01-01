package ai.tradepilot.backtest.pastday;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.analysis.judge.AiTradePlan;
import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.analysis.pasttest.PastReadJudge;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.indexes.DayPlan;
import ai.tradepilot.indexes.IndexPastDays;
import ai.tradepilot.indexes.PaperType;
import ai.tradepilot.indexes.Side;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** The AI's reads of an index become plans for the options desk (ADR-0200). */
class IndexDayReplayerTest {

  private static final Instant AT = Instant.parse("2026-12-30T06:00:00Z");

  @Test
  void sureReadsBecomePlansAndTheOthersAreShownAsMissed() {
    IndexPastDays days = mock(IndexPastDays.class);
    List<DayPlan> plans = new ArrayList<>();
    when(days.plans(any(), anyList()))
        .thenAnswer(c -> {
          plans.addAll(c.getArgument(1));
          return new IndexPastDays.Played(List.of(), Map.of(plans.getFirst(), "Too late."));
        });
    SetupJudgement sure = sell(4);

    DayResult result =
        new IndexDayReplayer(days, mock(PastReadJudge.class))
            .answers(
                "NIFTY50",
                LocalDate.of(2026, 12, 30),
                List.of(
                    new DayAnswer(AT, sure, null),
                    new DayAnswer(AT.plusSeconds(60), sell(2), null),
                    new DayAnswer(AT.plusSeconds(90), FuturesDeskTest.none(List.of()), null),
                    new DayAnswer(AT.plusSeconds(120), null, "late")));

    assertThat(plans)
        .containsExactly(
            new DayPlan(AT, PaperType.INTRADAY, Side.SELL, 26_100, 25_800, "It falls."));
    assertThat(result.missed())
        .extracting(DayResult.Missed::why)
        .containsExactly("Too late.", "The AI was not sure enough.");
    assertThat(result.missed().getFirst().what()).isEqualTo("Intraday sell");
  }

  private static SetupJudgement sell(int conviction) {
    return new SetupJudgement(
        true,
        Direction.SHORT,
        SetupType.BREAKOUT,
        conviction,
        "",
        "It falls.",
        List.of(),
        "It falls.",
        new AiTradePlan(26_100, 25_800, 0, 0, TradingStyle.INTRADAY));
  }
}
