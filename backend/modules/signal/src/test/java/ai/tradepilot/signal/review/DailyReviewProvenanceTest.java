package ai.tradepilot.signal.review;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** IR-02: which exchange owner may use a review, from whose private inputs taught it. */
class DailyReviewProvenanceTest {

  private static final UUID OWNER = UUID.fromString("00000000-0000-0000-0000-0000000000a1");
  private static final UUID NEXT_OWNER = UUID.fromString("00000000-0000-0000-0000-0000000000a2");

  /** Calls and outcomes only: anyone, and no owner at all, may use it. */
  @Test
  void aReviewWithoutPrivateInputsIsUsableByAnyOwner() {
    DailyReview r = review(false, null);

    assertThat(r.visibleTo(Optional.of(OWNER))).isTrue();
    assertThat(r.visibleTo(Optional.of(NEXT_OWNER))).isTrue();
    assertThat(r.visibleTo(Optional.empty())).isTrue();
  }

  /** Taught by the owner's inputs: only that owner; a replacement owner does not get it. */
  @Test
  void aReviewTaughtByTheOwnerStaysWithThatOwner() {
    DailyReview r = review(true, OWNER);

    assertThat(r.visibleTo(Optional.of(OWNER))).isTrue();
    assertThat(r.visibleTo(Optional.of(NEXT_OWNER))).isFalse();
    assertThat(r.visibleTo(Optional.empty())).isFalse();
  }

  /** Unknown provenance (rows before V43) is not used by anyone, but is not deleted either. */
  @Test
  void unknownProvenanceIsNotUsed() {
    DailyReview r = review(true, null);

    assertThat(r.visibleTo(Optional.of(OWNER))).isFalse();
    assertThat(r.visibleTo(Optional.empty())).isFalse();
  }

  /** An owner without owner inputs is a contradiction and is refused. */
  @Test
  void anOwnerWithoutOwnerInputsIsRefused() {
    assertThatThrownBy(() -> review(false, OWNER)).isInstanceOf(IllegalArgumentException.class);
  }

  /** A minimal review with the given provenance. */
  private static DailyReview review(boolean ownerInputs, UUID from) {
    Instant at = Instant.parse("2026-12-16T01:00:00Z");
    return new DailyReview(
        null,
        LocalDate.of(2026, 12, 15),
        "Asia/Kolkata",
        at.minusSeconds(86_400),
        at,
        1,
        1,
        0,
        BigDecimal.ONE,
        "summary",
        List.of("lesson"),
        true,
        "report",
        "facts",
        null,
        0,
        0,
        at,
        ownerInputs,
        from);
  }
}
