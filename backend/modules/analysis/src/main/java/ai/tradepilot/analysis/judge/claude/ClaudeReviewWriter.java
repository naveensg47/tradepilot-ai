package ai.tradepilot.analysis.judge.claude;

import ai.tradepilot.analysis.judge.AiCallInfo;
import ai.tradepilot.analysis.review.ReviewNotes;
import ai.tradepilot.analysis.review.ReviewWriter;
import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.JsonSchemaLocalValidation;
import com.anthropic.models.beta.AnthropicBeta;
import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.anthropic.models.beta.messages.BetaStopReason;
import com.anthropic.models.beta.messages.MessageCreateParams;
import com.anthropic.models.beta.messages.StructuredMessage;
import com.anthropic.models.beta.messages.StructuredMessageCreateParams;
import com.anthropic.models.beta.messages.StructuredOutputConfig;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Claude adapter of the nightly review (ADR-0043): one call a day, inside the same daily dollar cap
 * as the market reads ({@link DailyAiBudget}). Any failure comes back as unavailable notes.
 */
@Component
public class ClaudeReviewWriter implements ReviewWriter {

  private static final Logger log = LoggerFactory.getLogger(ClaudeReviewWriter.class);

  /** Version of the review prompt, stored with each review. */
  public static final String PROMPT_VERSION = "daily-review-v1";

  /** The fixed instructions of the review. */
  static final String SYSTEM_PROMPT =
      """
      You are the trading AI of an autopilot that trades gold (XAUTUSD) and Bitcoin perpetuals on a \
      practice (testnet) account. Each morning you review YESTERDAY's own calls: the trades you \
      planned, how each one ended, and the reasons the autopilot skipped a market read.

      Your job:
      1. A short summary for the trader: how the day went and the main reason, in plain words.
      2. 3 to 5 lessons for your own market reads today. They will be shown to you at every read, \
      next to your recent track record, so make them concrete and useful: which directions, \
      setups, times of day or price areas worked or failed, whether stops were too tight or targets \
      too far, whether you were missing moves (many skips while the market moved) or forcing \
      trades. Base every lesson only on the facts given. With few or no finished calls, say what \
      to watch for instead of inventing patterns.

      Points are price points (gold 1 point = $1 on the price). Round-trip trading costs are about \
      2.5 to 3 points on gold, so a win smaller than that is not a real win.
      """;

  private final RequestGuard guard;
  private final ClaudeSettings settings;
  private final DailyAiBudget budget;
  private final Clock clock;
  private final AnthropicClient client;

  /**
   * @param settings model, key and limits (shared with the market reads)
   * @param budget daily dollar and call caps
   * @param clock time source for latency
   */
  public ClaudeReviewWriter(ClaudeSettings settings, DailyAiBudget budget, Clock clock) {
    guard = settings.guard();
    this.settings = settings;
    this.budget = budget;
    this.clock = clock;
    this.client =
        settings.enabled()
            ? AnthropicOkHttpClient.builder()
                .apiKey(settings.apiKey())
                .timeout(settings.timeout())
                .maxRetries(2)
                .build()
            : null;
  }

  /** {@inheritDoc} */
  @Override
  public ReviewNotes write(String facts) {
    if (client == null) {
      return ReviewNotes.unavailable("No Claude API key configured", null);
    }
    String blocked = guard.blocked(clock.instant());
    if (blocked != null) return ReviewNotes.unavailable(blocked, null);
    if (facts == null || facts.isBlank())
      return ReviewNotes.unavailable("Missing AI request facts", null);
    Optional<String> refused = budget.tryReserve();
    if (refused.isPresent()) {
      log.warn("{}; the nightly review is written without the AI", refused.get());
      return ReviewNotes.unavailable(refused.get(), null);
    }
    ReviewNotes notes = call(facts);
    budget.settle(notes.call());
    return notes;
  }

  /** Sends the facts and reads the answer. */
  private ReviewNotes call(String facts) {
    long started = clock.millis();
    try {
      StructuredMessage<ClaudeReview> message = client.beta().messages().create(params(facts));
      guard.reset();
      AiCallInfo call =
          new AiCallInfo(
              message.model().asString(),
              message.usage().inputTokens(),
              message.usage().outputTokens(),
              clock.millis() - started);
      log.info(
          "Claude wrote the nightly review in {} ms ({} in / {} out tokens, model {})",
          call.latencyMillis(),
          call.inputTokens(),
          call.outputTokens(),
          call.model());
      Optional<BetaStopReason> stop = message.stopReason();
      if (stop.isPresent()
          && (stop.get().equals(BetaStopReason.REFUSAL)
              || stop.get().equals(BetaStopReason.MAX_TOKENS))) {
        return ReviewNotes.unavailable("Claude's review was cut off or declined", call);
      }
      Optional<ClaudeReview> review =
          message.content().stream()
              .flatMap(block -> block.text().stream())
              .map(text -> text.text())
              .findFirst();
      if (review.isEmpty() || review.get().summary() == null) {
        return ReviewNotes.unavailable("Claude's review had no answer", call);
      }
      List<String> lessons =
          review.get().lessons() == null
              ? List.of()
              : review.get().lessons().stream()
                  .filter(l -> l != null && !l.isBlank())
                  .limit(5)
                  .map(l -> clip(l.strip(), 300))
                  .toList();
      return new ReviewNotes(clip(review.get().summary().strip(), 800), lessons, call, null);
    } catch (RuntimeException e) {
      String detail = "Claude request failed";
      if (e instanceof com.anthropic.errors.AnthropicServiceException error
          && error.statusCode() == 400) detail = guard.rejected(error, clock.instant());
      else guard.reset();
      log.warn("ClaudeReviewWriter unavailable: {}", detail);
      return ReviewNotes.unavailable(
          detail, new AiCallInfo(settings.model(), 0, 0, clock.millis() - started));
    }
  }

  /** Builds the request: fixed system prompt, the day's facts, schema-constrained output. */
  StructuredMessageCreateParams<ClaudeReview> params(String facts) {
    return MessageCreateParams.builder()
        .model(settings.model())
        .maxTokens(settings.maxTokens())
        .system(SYSTEM_PROMPT)
        .addUserMessage(facts)
        .outputConfig(
            StructuredOutputConfig.<ClaudeReview>builder()
                .format(ClaudeReview.class, JsonSchemaLocalValidation.YES)
                .effort(BetaOutputConfig.Effort.of(settings.effort().toLowerCase(Locale.ROOT)))
                .build())
        .fallbacksDefault()
        .addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01)
        .build();
  }

  /** Cuts overly long text. */
  private static String clip(String text, int max) {
    return text.length() <= max ? text : text.substring(0, max - 1) + "…";
  }
}
