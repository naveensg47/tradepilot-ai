package ai.tradepilot.signal.review;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/** The one-line form of a journal note the nightly review reads. */
class JdbcTraderTradeNotesTest {

  @Test
  void formatsResultNoteAndTags() {
    assertThat(
            JdbcTraderTradeNotes.line(
                "BTCUSD",
                "LONG",
                "CLOSED",
                new BigDecimal("-12.4"),
                " late entry ",
                new String[] {"late-entry"}))
        .isEqualTo("BTCUSD LONG closed -12.40: late entry [late-entry]");
    assertThat(JdbcTraderTradeNotes.line("XAUTUSD", "SHORT", "OPEN", null, "", new String[0]))
        .isEqualTo("XAUTUSD SHORT open: (no text)");
  }
}
