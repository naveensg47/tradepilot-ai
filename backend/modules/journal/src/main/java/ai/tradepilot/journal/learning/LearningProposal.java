package ai.tradepilot.journal.learning;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/**
 * One version of a learning proposal (table {@code learning_proposal}, Flyway V46). Why the table
 * exists: replaying a day often shows something the trader would change; this keeps each idea, with
 * the evidence it came from and the trader's decision, without the app ever applying it.
 *
 * @param id row id
 * @param key the proposal, the same for every version
 * @param version 1 for the first, counting up
 * @param title short name
 * @param change what would change, in the trader's words
 * @param reason why, in the trader's words
 * @param evidence the replay it came from
 * @param status where this version stands
 * @param createdAt when this version was written
 * @param decidedAt when its status last moved on, or {@code null}
 */
public record LearningProposal(
    long id,
    UUID key,
    int version,
    String title,
    String change,
    String reason,
    Evidence evidence,
    ProposalStatus status,
    Instant createdAt,
    Instant decidedAt) {

  /** Requires the fields every version has. */
  public LearningProposal {
    Objects.requireNonNull(key, "key");
    Objects.requireNonNull(title, "title");
    Objects.requireNonNull(change, "change");
    Objects.requireNonNull(reason, "reason");
    Objects.requireNonNull(status, "status");
    Objects.requireNonNull(createdAt, "createdAt");
    evidence = evidence == null ? Evidence.NONE : evidence;
  }

  /**
   * The replay evidence a proposal came from. Every field may be empty.
   *
   * @param symbol instrument, or {@code null}
   * @param day the replayed day, or {@code null}
   * @param asOf the moment it was seen as of, or {@code null}
   * @param planIds plans it is about
   */
  public record Evidence(String symbol, LocalDate day, Instant asOf, List<Long> planIds) {

    /** No evidence. */
    public static final Evidence NONE = new Evidence(null, null, null, List.of());

    /** Copies the list. */
    public Evidence {
      planIds = planIds == null ? List.of() : List.copyOf(planIds);
    }
  }
}
