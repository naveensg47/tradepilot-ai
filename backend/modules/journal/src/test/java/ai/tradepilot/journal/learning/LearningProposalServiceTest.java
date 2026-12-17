package ai.tradepilot.journal.learning;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Tests the checks in {@link LearningProposalService} (R17). */
class LearningProposalServiceTest {

  @Test
  void trimsAndRequiresEveryText() {
    LearningProposalService.Draft d =
        LearningProposalService.check(new LearningProposalService.Draft(" t ", " c ", " r ", null));
    assertThat(d.title()).isEqualTo("t");
    assertThat(d.evidence()).isEqualTo(LearningProposal.Evidence.NONE);
    assertThatThrownBy(() ->
            LearningProposalService.check(new LearningProposalService.Draft(" ", "c", "r", null)))
        .hasMessageContaining("title");
  }

  @Test
  void refusesOversizedTextAndTooManyPlans() {
    String long_ = "x".repeat(LearningProposalService.MAX_TITLE + 1);
    assertThatThrownBy(() ->
            LearningProposalService.check(new LearningProposalService.Draft(long_, "c", "r", null)))
        .isInstanceOf(IllegalArgumentException.class);
    List<Long> plans = Collections.nCopies(LearningProposalService.MAX_PLANS + 1, 1L);
    assertThatThrownBy(() ->
            LearningProposalService.check(
                new LearningProposalService.Draft(
                    "t", "c", "r", new LearningProposal.Evidence(null, null, null, plans))))
        .hasMessageContaining("plans");
  }

  @Test
  void onlyThreeStatusesAreDecisions() {
    assertThat(ProposalStatus.ACCEPTED.isDecision()).isTrue();
    assertThat(ProposalStatus.REJECTED.isDecision()).isTrue();
    assertThat(ProposalStatus.WITHDRAWN.isDecision()).isTrue();
    assertThat(ProposalStatus.PROPOSED.isDecision()).isFalse();
    assertThat(ProposalStatus.SUPERSEDED.isDecision()).isFalse();
  }
}
