package ai.tradepilot.api.insights;

import ai.tradepilot.common.exchange.ExchangeOwner;
import ai.tradepilot.signal.ask.AskRefusedException;
import ai.tradepilot.signal.ask.AskService;
import ai.tradepilot.signal.ask.ChartQuestion;
import java.security.Principal;
import java.time.DateTimeException;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * "Ask the AI" on a chart (ADR-0125). Only the exchange owner's account may use it: answers tell
 * about the owner's open trades and each question spends the owner's AI money.
 */
@RestController
@RequestMapping("/api/v1/insights/questions")
public class ChartQuestionController {

  private final AskService service;
  private final ExchangeOwner owner;

  /**
   * @param service asks the AI and keeps the conversation
   * @param owner the only account allowed here
   */
  public ChartQuestionController(AskService service, ExchangeOwner owner) {
    this.service = service;
    this.owner = owner;
  }

  /**
   * The conversation of the last day on one instrument.
   *
   * @param symbol instrument
   * @param principal the signed-in account, which must be the exchange owner
   * @return the box's data
   * @throws ResponseStatusException 400 for an instrument that is not followed
   */
  @GetMapping
  public AskView get(@RequestParam String symbol, Principal principal) {
    UUID user = user(principal);
    try {
      return new AskView(
          service.enabled(),
          service.questionsLeft(),
          AskService.MAX_QUESTION,
          service.conversation(user, symbol).stream().map(AnswerView::from).toList());
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    }
  }

  /**
   * Asks one question; costs one AI call.
   *
   * @param body instrument, question and the browser's time zone
   * @param principal the signed-in account, which must be the exchange owner
   * @return the answer
   * @throws ResponseStatusException 400 for a bad question, 409 when switched off or still
   *     answering, 429 when today's money for questions is used up, 503 when the AI cannot answer
   */
  @PostMapping
  public AnswerView ask(@RequestBody NewQuestion body, Principal principal) {
    UUID user = user(principal);
    try {
      return AnswerView.from(
          service.ask(user, body.symbol(), body.question(), zone(body.timeZone())));
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    } catch (AskRefusedException e) {
      throw new ResponseStatusException(status(e.reason()), e.getMessage());
    }
  }

  /** The HTTP status of a refusal. */
  private static HttpStatus status(AskRefusedException.Reason reason) {
    return switch (reason) {
      case OFF, BUSY -> HttpStatus.CONFLICT;
      case LIMIT -> HttpStatus.TOO_MANY_REQUESTS;
      case UNAVAILABLE -> HttpStatus.SERVICE_UNAVAILABLE;
    };
  }

  /** The browser's time zone; UTC when it is missing or unknown. */
  private static ZoneId zone(String id) {
    try {
      return id == null || id.isBlank() ? ZoneOffset.UTC : ZoneId.of(id.strip());
    } catch (DateTimeException e) {
      return ZoneOffset.UTC;
    }
  }

  /** The signed-in owner's id. */
  private UUID user(Principal principal) {
    OwnerOnly.require(owner, principal);
    return UUID.fromString(principal.getName());
  }

  /**
   * Body of a question.
   *
   * @param symbol instrument, for example XAUTUSD
   * @param question what the trader asks, at most 300 characters
   * @param timeZone the browser's time zone, for example Asia/Kolkata; optional
   */
  public record NewQuestion(String symbol, String question, String timeZone) {}

  /**
   * The box's data.
   *
   * @param enabled whether questions are allowed
   * @param questionsLeft about how many more fit today
   * @param maxLength longest question in characters
   * @param conversation the last day's questions, oldest first
   */
  public record AskView(
      boolean enabled, int questionsLeft, int maxLength, List<AnswerView> conversation) {}

  /**
   * One question with its answer.
   *
   * @param askedAt when
   * @param price the market's price when asked, a decimal string, or {@code null}
   * @param question the question
   * @param answer the answer
   * @param changesMind what would change the AI's view, or {@code null}
   */
  public record AnswerView(
      Instant askedAt, String price, String question, String answer, String changesMind) {

    /** Converts a stored question. */
    static AnswerView from(ChartQuestion q) {
      return new AnswerView(
          q.askedAt(),
          q.price() == null ? null : q.price().stripTrailingZeros().toPlainString(),
          q.question(),
          q.answer(),
          q.changesMind());
    }
  }
}
