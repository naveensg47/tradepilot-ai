package ai.tradepilot.signal.feedback;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.DecisionRepository;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Unit tests of {@link CallFeedbackService}. */
class CallFeedbackServiceTest {

  static final Instant NOW = Instant.parse("2026-12-11T20:00:00Z");

  private final CallFeedbackRepository repository = mock(CallFeedbackRepository.class);
  private final DecisionRepository decisions = mock(DecisionRepository.class);
  private final CallFeedbackService service =
      new CallFeedbackService(repository, decisions, Clock.fixed(NOW, ZoneOffset.UTC));

  @Test
  void storesATrimmedNoteOnAKnownRead() {
    when(decisions.findById(7L)).thenReturn(Optional.of(mock(Decision.class)));
    when(repository.save(eq(7L), eq(Verdict.BAD), eq("Too early"), eq(NOW)))
        .thenReturn(feedback(Verdict.BAD, "Too early"));

    assertThat(service.give(7L, Verdict.BAD, "  Too early ").note()).isEqualTo("Too early");
  }

  @Test
  void refusesAnUnknownReadOrALongNote() {
    when(decisions.findById(8L)).thenReturn(Optional.empty());
    assertThatThrownBy(() -> service.give(8L, Verdict.GOOD, null))
        .isInstanceOf(NoSuchElementException.class);
    assertThatThrownBy(() -> service.give(8L, Verdict.GOOD, "x".repeat(501)))
        .isInstanceOf(IllegalArgumentException.class);
    verify(repository, never()).save(anyLong(), any(), any(), any());
  }

  @Test
  void writesTheNewestFeedbackForTheAiRead() {
    String lines =
        CallFeedbackService.lines(
            List.of(feedback(Verdict.BAD, "Entered into resistance"), feedback(Verdict.GOOD, " ")));

    assertThat(lines)
        .startsWith("- the trader's own feedback")
        .contains("  - Dec 11 14:15 XAUTUSD LONG BREAKOUT: thumbs down - Entered into resistance")
        .contains("XAUTUSD LONG BREAKOUT: thumbs up\n");
    assertThat(CallFeedbackService.lines(List.of())).isEmpty();
  }

  @Test
  void aBrokenStoreNeverBreaksARead() {
    when(repository.changedBetween(any(), any(), eq("XAUTUSD")))
        .thenThrow(new IllegalStateException("db down"));

    assertThat(service.forRead("XAUTUSD")).isEmpty();
    assertThat(service.forReview(NOW.minusSeconds(60), NOW)).isEmpty();
  }

  private static CallFeedback feedback(Verdict verdict, String note) {
    Instant read = Instant.parse("2026-12-11T14:15:00Z");
    return new CallFeedback(
        7L, "XAUTUSD", read, "SIGNAL", "LONG", "BREAKOUT", verdict, note, NOW, NOW);
  }
}
