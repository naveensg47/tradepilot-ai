package ai.tradepilot.notification;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.indexes.IndexSuggestion;
import ai.tradepilot.indexes.IndexSuggestion.State;
import ai.tradepilot.indexes.IndexSuggestionEvent;
import ai.tradepilot.indexes.Side;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** Tests the wording of the index suggestion messages (ADR-0195). */
class IndexSuggestionAlertTest {

  private static final LocalDate DAY = LocalDate.of(2027, 1, 4);

  private final IndexSuggestionAlert alert = new IndexSuggestionAlert(null);

  @Test
  void saysWhatToDoAndThatItIsOnPaper() {
    assertThat(alert.text(event(State.WAITING, null, null)))
        .contains("Buy Nifty 50 at the next market open", "Stop 275 points", "target 550 points")
        .endsWith("On paper only, no order is placed.");
    assertThat(alert.text(event(State.RUNNING, "25200", null)))
        .contains("started at 25,200", "Stop 24,925, target 25,750");
  }

  @Test
  void saysTheResultAfterCosts() {
    assertThat(alert.text(event(State.TARGET, "25200", "25750"))).contains("+530 points");
    assertThat(alert.text(event(State.STOPPED, "25200", "24925"))).contains("-295 points");
  }

  /** A buy in a state. */
  private static IndexSuggestionEvent event(State state, String entry, String exit) {
    return new IndexSuggestionEvent(
        "Nifty 50",
        new IndexSuggestion(
            1L,
            "NIFTY50",
            DAY,
            Side.BUY,
            state,
            new BigDecimal("275"),
            new BigDecimal("550"),
            65,
            entry == null ? null : DAY.plusDays(1),
            entry == null ? null : new BigDecimal(entry),
            exit == null ? null : DAY.plusDays(2),
            exit == null ? null : new BigDecimal(exit),
            exit == null ? null : new BigDecimal("20"),
            Instant.EPOCH));
  }
}
