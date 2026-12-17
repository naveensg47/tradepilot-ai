package ai.tradepilot.journal.learning;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * The trader's learning proposals (R17, ADR-0088): write one from replay evidence, revise it as a
 * new version, and decide on it. Private: every call is scoped to the signed-in user.
 *
 * <p>No automatic adoption: this service is the only reader of the proposals and it never changes a
 * setting, a strategy or the AI's prompt. {@code LearningProposalIT} pins that only the API depends
 * on it.
 */
@Service
public class LearningProposalService {

  private static final Logger log = LoggerFactory.getLogger(LearningProposalService.class);

  /** Longest title, in characters. */
  public static final int MAX_TITLE = 120;

  /** Longest change or reason text, in characters. */
  public static final int MAX_TEXT = 2000;

  /** Most plans one proposal can cite. */
  public static final int MAX_PLANS = 50;

  /** Most proposals listed. */
  public static final int MAX_LISTED = 200;

  private final LearningProposalRepository repository;
  private final Clock clock;

  /**
   * @param repository storage
   * @param clock time source
   */
  public LearningProposalService(LearningProposalRepository repository, Clock clock) {
    this.repository = repository;
    this.clock = clock;
  }

  /**
   * What the trader writes.
   *
   * @param title short name
   * @param change what would change
   * @param reason why
   * @param evidence the replay it came from, or {@code null}
   */
  public record Draft(
      String title, String change, String reason, LearningProposal.Evidence evidence) {}

  /**
   * Writes a new proposal as version 1.
   *
   * @param userId owner
   * @param draft the words and evidence
   * @return the stored version
   * @throws IllegalArgumentException when a field is empty or too long
   */
  public LearningProposal propose(UUID userId, Draft draft) {
    LearningProposal stored =
        repository.insert(userId, version(UUID.randomUUID(), 1, check(draft)));
    log.info("Learning proposal {} v1 written", stored.key());
    return stored;
  }

  /**
   * Adds a new version of a waiting proposal; the one it replaces becomes SUPERSEDED.
   *
   * @param userId owner
   * @param key the proposal
   * @param draft the new words and evidence
   * @return the new version
   * @throws NoSuchElementException when the proposal is not the user's
   * @throws IllegalStateException when the newest version has already been decided
   */
  @Transactional
  public LearningProposal revise(UUID userId, UUID key, Draft draft) {
    Draft checked = check(draft);
    LearningProposal newest = newest(userId, key);
    if (newest.status() != ProposalStatus.PROPOSED) {
      throw new IllegalStateException("This proposal was already " + plain(newest.status()) + ".");
    }
    repository.setStatus(userId, newest.id(), ProposalStatus.SUPERSEDED, clock.instant());
    LearningProposal stored =
        repository.insert(userId, version(key, newest.version() + 1, checked));
    log.info("Learning proposal {} v{} written", key, stored.version());
    return stored;
  }

  /**
   * Records the trader's decision on the newest version. Accepting applies nothing.
   *
   * @param userId owner
   * @param key the proposal
   * @param decision ACCEPTED, REJECTED or WITHDRAWN
   * @return the version with its new status
   * @throws IllegalArgumentException for any other status
   * @throws NoSuchElementException when the proposal is not the user's
   * @throws IllegalStateException when it was already decided
   */
  @Transactional
  public LearningProposal decide(UUID userId, UUID key, ProposalStatus decision) {
    if (decision == null || !decision.isDecision()) {
      throw new IllegalArgumentException("Choose accepted, rejected or withdrawn.");
    }
    LearningProposal newest = newest(userId, key);
    if (newest.status() != ProposalStatus.PROPOSED) {
      throw new IllegalStateException("This proposal was already " + plain(newest.status()) + ".");
    }
    Instant at = clock.instant();
    repository.setStatus(userId, newest.id(), decision, at);
    log.info("Learning proposal {} v{} {}", key, newest.version(), decision);
    return new LearningProposal(
        newest.id(),
        newest.key(),
        newest.version(),
        newest.title(),
        newest.change(),
        newest.reason(),
        newest.evidence(),
        decision,
        newest.createdAt(),
        at);
  }

  /**
   * Every version of one proposal, oldest first.
   *
   * @param userId owner
   * @param key the proposal
   * @return the versions
   * @throws NoSuchElementException when the proposal is not the user's
   */
  public List<LearningProposal> history(UUID userId, UUID key) {
    List<LearningProposal> versions = repository.versions(userId, key);
    if (versions.isEmpty()) {
      throw new NoSuchElementException("No such proposal");
    }
    return versions;
  }

  /**
   * The newest version of each proposal, newest first.
   *
   * @param userId owner
   * @return at most {@link #MAX_LISTED}
   */
  public List<LearningProposal> list(UUID userId) {
    return repository.latest(userId, MAX_LISTED);
  }

  /** The newest version, or not found. */
  private LearningProposal newest(UUID userId, UUID key) {
    List<LearningProposal> versions = history(userId, key);
    return versions.get(versions.size() - 1);
  }

  /** A new PROPOSED version. */
  private LearningProposal version(UUID key, int version, Draft d) {
    return new LearningProposal(
        0,
        key,
        version,
        d.title(),
        d.change(),
        d.reason(),
        d.evidence(),
        ProposalStatus.PROPOSED,
        clock.instant(),
        null);
  }

  /** Trims and checks the words; refuses empty or oversized ones. */
  static Draft check(Draft d) {
    if (d == null) {
      throw new IllegalArgumentException("Write a title, the change and why.");
    }
    String title = text(d.title(), MAX_TITLE, "title");
    String change = text(d.change(), MAX_TEXT, "change");
    String reason = text(d.reason(), MAX_TEXT, "reason");
    LearningProposal.Evidence e =
        d.evidence() == null ? LearningProposal.Evidence.NONE : d.evidence();
    if (e.planIds().size() > MAX_PLANS) {
      throw new IllegalArgumentException("Cite at most " + MAX_PLANS + " plans.");
    }
    return new Draft(title, change, reason, e);
  }

  /** One trimmed, required text. */
  private static String text(String value, int max, String name) {
    String v = value == null ? "" : value.strip();
    if (v.isEmpty()) {
      throw new IllegalArgumentException("The " + name + " is empty.");
    }
    if (v.length() > max) {
      throw new IllegalArgumentException("The " + name + " is longer than " + max + " characters.");
    }
    return v;
  }

  /** A status in lower-case words. */
  private static String plain(ProposalStatus s) {
    return s.name().toLowerCase(java.util.Locale.ROOT);
  }
}
