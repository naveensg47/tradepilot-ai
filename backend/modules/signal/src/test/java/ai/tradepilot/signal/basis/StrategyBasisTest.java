package ai.tradepilot.signal.basis;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.strategy.SetupFamily;
import ai.tradepilot.signal.basis.StrategyBasis.Origin;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** The plain strategy names (ADR-0129) and what counts as a suggested trade. */
class StrategyBasisTest {

  /** Words an ordinary trader should not have to know. */
  private static final String JARGON = "(?i).*(liquidity|sweep|momentum|EMA|RSI|regime|_).*";

  @ParameterizedTest
  @EnumSource(value = SetupType.class, mode = EnumSource.Mode.EXCLUDE, names = "NONE")
  void everySetupHasAPlainName(SetupType type) {
    StrategyBasis basis = StrategyBasis.of(type, Origin.AI_READ, "why");

    assertThat(basis.code()).isEqualTo(type.name());
    assertThat(basis.name()).isNotBlank().doesNotMatch(JARGON);
    assertThat(basis.meaning()).endsWith(".").doesNotMatch(JARGON);
  }

  @ParameterizedTest
  @EnumSource(SetupFamily.class)
  void everyAdoptedStrategyIsNamedAsTheTradersOwn(SetupFamily family) {
    StrategyBasis basis = StrategyBasis.adopted("Copper Falcon", family, null);

    assertThat(basis.name()).startsWith("Copper Falcon · ").doesNotMatch(JARGON);
    assertThat(basis.origin()).isEqualTo(Origin.ADOPTED);
    assertThat(basis.line()).endsWith("(Your adopted strategy)");
    assertThat(basis.reason()).isNull();
  }

  @Test
  void anIdeaTheAiSuggestedKeepsItsStrategyWhenARuleStoppedIt() {
    SetupJudgement idea =
        new SetupJudgement(
            true,
            Direction.LONG,
            SetupType.BREAK_RETEST,
            4,
            "-",
            "The long version.",
            List.of(),
            "Buying: the old ceiling now holds as a floor.");

    StrategyBasis basis = StrategyBasis.suggested(idea);

    assertThat(basis.line()).isEqualTo("Break and retest (AI market read)");
    assertThat(basis.reason()).isEqualTo("Buying: the old ceiling now holds as a floor.");
  }

  @Test
  void noTradeHasNoStrategy() {
    SetupJudgement no =
        new SetupJudgement(false, null, SetupType.NONE, 1, "-", "Quiet.", List.of(), null);

    assertThat(StrategyBasis.suggested(no)).isNull();
    assertThat(StrategyBasis.suggested(null)).isNull();
    assertThat(StrategyBasis.of(SetupType.NONE, Origin.AI_READ, "x")).isNull();
  }
}
