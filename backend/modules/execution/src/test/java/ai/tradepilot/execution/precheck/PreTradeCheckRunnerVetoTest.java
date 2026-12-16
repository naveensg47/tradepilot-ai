package ai.tradepilot.execution.precheck;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.execution.autopilot.TradingMode;
import ai.tradepilot.risk.discipline.DisciplineState;
import ai.tradepilot.risk.discipline.PreTradeVerdict;
import ai.tradepilot.risk.discipline.VetoCode;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;

/** An exchange order waits for a clean exchange check, and the stored check says so (ADR-0068). */
class PreTradeCheckRunnerVetoTest {

  private static final PreTradeVerdict ALLOWED =
      new PreTradeVerdict(true, DisciplineState.ACTIVE, List.of(), BigDecimal.ONE);

  @Test
  void exchangeModeBeforeACleanCheckIsVetoed() {
    PreTradeVerdict v = PreTradeCheckRunner.notVerifiedYet(ALLOWED, TradingMode.EXCHANGE, false);
    assertThat(v.allowed()).isFalse();
    assertThat(v.vetoes())
        .singleElement()
        .extracting(x -> x.code())
        .isEqualTo(VetoCode.EXCHANGE_NOT_VERIFIED);
  }

  @Test
  void cleanCheckAndPaperModeAreUnchanged() {
    assertThat(PreTradeCheckRunner.notVerifiedYet(ALLOWED, TradingMode.EXCHANGE, true))
        .isSameAs(ALLOWED);
    assertThat(PreTradeCheckRunner.notVerifiedYet(ALLOWED, TradingMode.PAPER, false))
        .isSameAs(ALLOWED);
  }
}
