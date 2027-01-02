package ai.tradepilot.signal.closed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.signal.pipeline.WeekendPrep;
import java.time.Instant;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Tests that gold is shut only once its weekend has started. */
class GoldClosedTest {

  @Test
  void isShutFromTheCloseOnwards() {
    Instant close = Instant.parse("2027-01-01T22:00:00Z");
    Instant reopen = Instant.parse("2027-01-03T23:00:00Z");
    WeekendPrep weekends = mock(WeekendPrep.class);
    when(weekends.weekend(eq("XAUTUSD"), any()))
        .thenReturn(Optional.of(new WeekendPrep.Weekend(close, reopen)));
    GoldClosed gold = new GoldClosed(weekends);

    assertThat(gold.closedAt(close.minusSeconds(1))).as("heading for the weekend").isEmpty();
    assertThat(gold.closedAt(close).getFirst().opensAt()).isEqualTo(reopen);
    assertThat(gold.closedAt(close).getFirst().follows()).isNull();
  }
}
