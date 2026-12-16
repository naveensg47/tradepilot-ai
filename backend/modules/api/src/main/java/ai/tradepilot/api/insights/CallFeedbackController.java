package ai.tradepilot.api.insights;

import ai.tradepilot.common.exchange.ExchangeOwner;
import ai.tradepilot.signal.feedback.CallFeedback;
import ai.tradepilot.signal.feedback.CallFeedbackService;
import ai.tradepilot.signal.feedback.Verdict;
import java.security.Principal;
import java.time.Instant;
import java.util.List;
import java.util.NoSuchElementException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * The trader's thumbs up or down on AI calls (ADR-0046). The id is the market read's id, the same
 * {@code decisionId} the scorecard and AI Insights show. Requires a signed-in user, like the rest
 * of AI Insights.
 */
@RestController
@RequestMapping("/api/v1/insights/calls")
public class CallFeedbackController {

  private final CallFeedbackService feedback;
  private final ExchangeOwner owner;

  /**
   * @param feedback stores the feedback and hands it to the AI
   * @param owner the only account allowed here (ADR-0071)
   */
  public CallFeedbackController(CallFeedbackService feedback, ExchangeOwner owner) {
    this.owner = owner;
    this.feedback = feedback;
  }

  /**
   * Feedback given in the last days, newest first, so the screen can show which calls are rated.
   *
   * @param days 1 to 90, default 7
   * @return the feedback
   * @throws ResponseStatusException 400 for days outside 1 to 90
   * @param principal the signed-in account, which must be the exchange owner
   */
  @GetMapping("/feedback")
  public List<CallFeedbackView> recent(
      @RequestParam(defaultValue = "7") int days, Principal principal) {
    OwnerOnly.require(owner, principal);
    try {
      return feedback.lastDays(days).stream().map(CallFeedbackView::from).toList();
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    }
  }

  /**
   * Gives or changes the feedback on one read.
   *
   * @param id the read ({@code decisionId})
   * @param body thumbs up or down and an optional note
   * @return the stored feedback
   * @throws ResponseStatusException 403 for another account, 404 for an unknown read, 400 for a bad
   *     body
   * @param principal the signed-in account, which must be the exchange owner
   */
  @PutMapping("/{id}/feedback")
  public CallFeedbackView give(
      @PathVariable long id, @RequestBody FeedbackRequest body, Principal principal) {
    OwnerOnly.require(owner, principal);
    if (body == null || body.verdict() == null) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "verdict must be GOOD or BAD");
    }
    try {
      return CallFeedbackView.from(feedback.give(id, body.verdict(), body.note()));
    } catch (NoSuchElementException e) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, e.getMessage());
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    }
  }

  /**
   * Takes the feedback off one read.
   *
   * @param id the read ({@code decisionId})
   * @return 204, or 404 when there was none
   * @param principal the signed-in account, which must be the exchange owner
   */
  @DeleteMapping("/{id}/feedback")
  public ResponseEntity<Void> remove(@PathVariable long id, Principal principal) {
    OwnerOnly.require(owner, principal);
    return feedback.remove(id)
        ? ResponseEntity.noContent().build()
        : ResponseEntity.notFound().build();
  }

  /**
   * Body of a thumbs up or down.
   *
   * @param verdict GOOD (thumbs up) or BAD (thumbs down)
   * @param note optional, at most 500 characters
   */
  public record FeedbackRequest(Verdict verdict, String note) {}

  /**
   * One piece of feedback as the screen shows it.
   *
   * @param decisionId the read
   * @param symbol instrument
   * @param readAt when the read was made
   * @param outcome SIGNAL or SKIPPED
   * @param direction LONG or SHORT, or {@code null} for no trade
   * @param setupType the setup, or {@code null}
   * @param verdict GOOD or BAD
   * @param note the trader's words, or {@code null}
   * @param updatedAt last changed
   */
  public record CallFeedbackView(
      long decisionId,
      String symbol,
      Instant readAt,
      String outcome,
      String direction,
      String setupType,
      String verdict,
      String note,
      Instant updatedAt) {

    /**
     * Maps the domain record.
     *
     * @param f the feedback
     * @return the view
     */
    static CallFeedbackView from(CallFeedback f) {
      return new CallFeedbackView(
          f.decisionId(),
          f.symbol(),
          f.readAt(),
          f.outcome(),
          f.direction(),
          f.setupType(),
          f.verdict().name(),
          f.note(),
          f.updatedAt());
    }
  }
}
