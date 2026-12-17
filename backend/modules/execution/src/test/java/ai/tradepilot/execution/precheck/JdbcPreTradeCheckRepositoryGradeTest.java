package ai.tradepilot.execution.precheck;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.risk.quality.SetupGrade;
import org.junit.jupiter.api.Test;

/** How setup grades are written to {@code pre_trade_check.setup_grade} (IR-08). */
class JdbcPreTradeCheckRepositoryGradeTest {

  @Test
  void gradedChecksKeepTheirGrade() {
    assertThat(JdbcPreTradeCheckRepository.storedGrade(SetupGrade.A_PLUS)).isEqualTo("A_PLUS");
    assertThat(JdbcPreTradeCheckRepository.storedGrade(SetupGrade.STANDARD)).isEqualTo("STANDARD");
  }

  /** Grading off is stored as "no grade", never as A_PLUS, and fits the V35 check constraint. */
  @Test
  void ungradedChecksStoreNoGrade() {
    assertThat(JdbcPreTradeCheckRepository.storedGrade(SetupGrade.UNGRADED)).isNull();
    assertThat(JdbcPreTradeCheckRepository.storedGrade(null)).isNull();
  }
}
