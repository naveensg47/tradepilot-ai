package ai.tradepilot.signal.ask;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * One question about a chart with its answer (ADR-0125).
 *
 * <p><b>Table {@code chart_question}</b> (Flyway V70). Why it exists: the last questions are shown
 * again and sent along so a follow-up makes sense, and what they cost must count in the daily
 * limits after a restart too.
 *
 * @param id database id, {@code null} before it is saved
 * @param userId who asked
 * @param symbol instrument
 * @param askedAt when
 * @param price the market's price when asked, {@code null} when unknown
 * @param question the question
 * @param answer the answer, {@code null} when the call was billed but gave none
 * @param changesMind what would change the AI's view, or {@code null}
 * @param promptVersion version of the prompt
 * @param aiModel model that answered
 * @param inputTokens prompt tokens billed
 * @param outputTokens answer tokens billed
 * @param costDollars what the call cost
 */
public record ChartQuestion(
    Long id,
    UUID userId,
    String symbol,
    Instant askedAt,
    BigDecimal price,
    String question,
    String answer,
    String changesMind,
    String promptVersion,
    String aiModel,
    long inputTokens,
    long outputTokens,
    BigDecimal costDollars) {

  /** Requires the identifying fields. */
  public ChartQuestion {
    Objects.requireNonNull(userId, "userId");
    Objects.requireNonNull(symbol, "symbol");
    Objects.requireNonNull(askedAt, "askedAt");
    Objects.requireNonNull(question, "question");
    Objects.requireNonNull(promptVersion, "promptVersion");
    Objects.requireNonNull(aiModel, "aiModel");
    Objects.requireNonNull(costDollars, "costDollars");
  }
}
