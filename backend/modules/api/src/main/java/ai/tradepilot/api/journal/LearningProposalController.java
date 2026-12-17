package ai.tradepilot.api.journal;

import ai.tradepilot.journal.learning.LearningProposal;
import ai.tradepilot.journal.learning.LearningProposalService;
import ai.tradepilot.journal.learning.ProposalStatus;
import java.security.Principal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.UUID;
import java.util.function.Supplier;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * The trader's private learning proposals (R17, ADR-0088): ideas written from a day replay,
 * versioned, each with the trader's own decision. Another account's proposal is "not found".
 * Accepting one changes nothing in the app.
 */
@RestController
@RequestMapping("/api/v1/learning-proposals")
public class LearningProposalController {

  private final LearningProposalService proposals;

  /**
   * @param proposals the proposals
   */
  public LearningProposalController(LearningProposalService proposals) {
    this.proposals = proposals;
  }

  /**
   * The newest version of each of the trader's proposals, newest first.
   *
   * @param principal signed-in user
   * @return the proposals
   */
  @GetMapping
  public List<LearningProposal> list(Principal principal) {
    return proposals.list(user(principal));
  }

  /**
   * Every version of one proposal, oldest first.
   *
   * @param principal signed-in user
   * @param key the proposal
   * @return the versions
   */
  @GetMapping("/{key}")
  public List<LearningProposal> history(Principal principal, @PathVariable UUID key) {
    return call(() -> proposals.history(user(principal), key));
  }

  /**
   * Writes a new proposal.
   *
   * @param principal signed-in user
   * @param body the words and evidence
   * @return version 1
   */
  @PostMapping
  @ResponseStatus(HttpStatus.CREATED)
  public LearningProposal propose(Principal principal, @RequestBody DraftBody body) {
    return call(() -> proposals.propose(user(principal), body.draft()));
  }

  /**
   * Adds a new version of a waiting proposal.
   *
   * @param principal signed-in user
   * @param key the proposal
   * @param body the new words and evidence
   * @return the new version
   */
  @PostMapping("/{key}/versions")
  @ResponseStatus(HttpStatus.CREATED)
  public LearningProposal revise(
      Principal principal, @PathVariable UUID key, @RequestBody DraftBody body) {
    return call(() -> proposals.revise(user(principal), key, body.draft()));
  }

  /**
   * Records the trader's decision. Accepting applies nothing: the trader makes the change.
   *
   * @param principal signed-in user
   * @param key the proposal
   * @param body {@code {"decision":"ACCEPTED"}}, REJECTED or WITHDRAWN
   * @return the decided version
   */
  @PostMapping("/{key}/decision")
  public LearningProposal decide(
      Principal principal, @PathVariable UUID key, @RequestBody DecisionBody body) {
    ProposalStatus decision;
    try {
      decision =
          ProposalStatus.valueOf(
              body.decision() == null ? "" : body.decision().strip().toUpperCase(Locale.ROOT));
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "Choose accepted, rejected or withdrawn.");
    }
    return call(() -> proposals.decide(user(principal), key, decision));
  }

  /**
   * A proposal as the trader writes it.
   *
   * @param title short name
   * @param change what would change
   * @param reason why
   * @param symbol replayed instrument, or {@code null}
   * @param day replayed day, or {@code null}
   * @param asOf replay moment, or {@code null}
   * @param planIds plans it is about, or {@code null}
   */
  public record DraftBody(
      String title,
      String change,
      String reason,
      String symbol,
      LocalDate day,
      Instant asOf,
      List<Long> planIds) {

    /** The service's draft. */
    LearningProposalService.Draft draft() {
      return new LearningProposalService.Draft(
          title, change, reason, new LearningProposal.Evidence(symbol, day, asOf, planIds));
    }
  }

  /**
   * A decision.
   *
   * @param decision ACCEPTED, REJECTED or WITHDRAWN
   */
  public record DecisionBody(String decision) {}

  /** Runs a call, turning its refusals into 400, 404 and 409. */
  private static <T> T call(Supplier<T> action) {
    try {
      return action.get();
    } catch (NoSuchElementException e) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No such proposal");
    } catch (IllegalStateException e) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, e.getMessage());
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    }
  }

  /** The signed-in user's id. */
  private static UUID user(Principal principal) {
    try {
      return UUID.fromString(principal.getName());
    } catch (RuntimeException e) {
      throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in again");
    }
  }
}
