package ai.tradepilot.journal.learning;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Storage of learning proposals; every method is scoped to one user (R17). */
public interface LearningProposalRepository {

  /**
   * Stores a new version.
   *
   * @param userId owner
   * @param proposal the version; its id is ignored
   * @return the stored version with its id
   */
  LearningProposal insert(UUID userId, LearningProposal proposal);

  /**
   * Moves a version's status on.
   *
   * @param userId owner
   * @param id the version's row id
   * @param status new status
   * @param at when
   */
  void setStatus(UUID userId, long id, ProposalStatus status, Instant at);

  /**
   * Every version of one proposal, oldest first.
   *
   * @param userId owner
   * @param key the proposal
   * @return versions; empty when the proposal is not the user's
   */
  List<LearningProposal> versions(UUID userId, UUID key);

  /**
   * The newest version of each of the user's proposals, newest first.
   *
   * @param userId owner
   * @param limit most proposals
   * @return the proposals
   */
  List<LearningProposal> latest(UUID userId, int limit);
}
