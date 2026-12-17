package ai.tradepilot.analysis.judge;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.RecordComponent;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

/**
 * Pins the AI's bounds (R16, ADR-0087): nothing the AI can answer carries a risk, size, leverage or
 * quantity, so no AI output can change risk silently. Code sizes every trade (ADR-0014). If someone
 * adds such a field to a verdict type, this test fails and the change needs its own ADR.
 */
class AiCannotSetRiskTest {

  /** Words that would let an answer move money. */
  private static final List<String> FORBIDDEN =
      List.of(
          "risk", "size", "leverage", "qty", "quantity", "contracts", "lot", "equity", "margin");

  /** Every type the AI's answer is parsed into. */
  private static final List<Class<? extends Record>> VERDICT_TYPES =
      List.of(SetupJudgement.class, AiTradePlan.class, ReadyTrade.class);

  @Test
  void verdictTypesHoldNoRiskOrSizeField() {
    List<String> offending = new ArrayList<>();
    for (Class<? extends Record> type : VERDICT_TYPES) {
      for (RecordComponent c : type.getRecordComponents()) {
        String name = c.getName().toLowerCase(Locale.ROOT);
        if (FORBIDDEN.stream().anyMatch(name::contains)) {
          offending.add(type.getSimpleName() + "." + c.getName());
        }
      }
    }
    assertThat(offending).as("AI verdict fields that could change risk").isEmpty();
  }

  @Test
  void invalidAnswersCannotBeBuilt() {
    // A trade without a direction, a ready trade with its stop on the wrong side, a plan without
    // a stop: each is refused when the answer is parsed, so it never reaches the signal stage.
    org.assertj.core.api.Assertions.assertThatThrownBy(() ->
            new SetupJudgement(
                true, null, SetupType.BREAKOUT, 3, "x", "y", List.of(), null, null, List.of()))
        .isInstanceOf(IllegalArgumentException.class);
    org.assertj.core.api.Assertions.assertThatThrownBy(() ->
            new ReadyTrade(
                ai.tradepilot.common.domain.Direction.LONG,
                SetupType.BREAKOUT,
                3,
                100,
                101,
                110,
                0,
                0,
                30,
                "r"))
        .isInstanceOf(IllegalArgumentException.class);
    org.assertj.core.api.Assertions.assertThatThrownBy(() -> new AiTradePlan(0, 110, 0, 0))
        .isInstanceOf(IllegalArgumentException.class);
  }
}
