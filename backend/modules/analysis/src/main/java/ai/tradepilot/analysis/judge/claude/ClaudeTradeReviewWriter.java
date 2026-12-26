package ai.tradepilot.analysis.judge.claude;

import ai.tradepilot.analysis.judge.AiCallInfo;
import ai.tradepilot.analysis.tradereview.TradeReviewNotes;
import ai.tradepilot.analysis.tradereview.TradeReviewWriter;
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
import java.util.Locale;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Claude adapter of the trade review (ADR-0135): one call per closed trade, inside the same daily
 * dollar cap as the market reads ({@link DailyAiBudget}). Any failure comes back as unavailable
 * notes.
 */
@Component
public class ClaudeTradeReviewWriter implements TradeReviewWriter {

  private static final Logger log = LoggerFactory.getLogger(ClaudeTradeReviewWriter.class);

  /** Version of the prompt, stored with each review. */
  public static final String PROMPT_VERSION = "trade-review-v1";

  /** Longest text kept per part. */
  private static final int MAX_TEXT = 300;

  /** The fixed instructions. */
  static final String SYSTEM_PROMPT =
      """
      You are the trading AI of an autopilot that trades gold (XAUTUSD) and Bitcoin perpetuals. One \
      of your trades has just closed. Look back at it honestly: what went right, what went wrong, \
      the main cause, and one lesson for your next trades. The trader reads this, and you will see \
      the lesson again at your next market reads.

      How to judge:
      - Judge the decision, not only the result. A good plan can lose and a bad plan can win. Say \
      so when that is what happened.
      - One trade proves little. When the plan was sound and it just did not work, the cause is \
      NORMAL_LOSS and the lesson is to keep taking that kind of trade. Do not invent a mistake.
      - Never write a lesson that says to stop trading a side, a market or a setup because of this \
      one trade. Say what to check or do differently in the same situation.
      - Base everything only on the facts given. Compare what you wrote when you planned it with \
      what the candles did. "Best" and "worst" are the furthest the price went for and against the \
      trade while it was open.
      - STOP_TOO_CLOSE only when the facts show the price turning back your way right after the \
      stop, or a stop inside the size of the candles before the entry.
      - A multi-day breakout is a fixed rule, not your read: judge how it went, not the choice.

      Prices are the real market's. Points are price points. The result in dollars is after fees. \
      Times are UTC.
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
  public ClaudeTradeReviewWriter(ClaudeSettings settings, DailyAiBudget budget, Clock clock) {
    this.guard = settings.guard();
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
  public TradeReviewNotes write(String facts) {
    if (client == null) {
      return TradeReviewNotes.unavailable("No Claude API key configured", null);
    }
    String blocked = guard.blocked(clock.instant());
    if (blocked != null) {
      return TradeReviewNotes.unavailable(blocked, null);
    }
    Optional<String> refused = budget.tryReserve();
    if (refused.isPresent()) {
      log.warn("{}; the trade review waits", refused.get());
      return TradeReviewNotes.unavailable(refused.get(), null);
    }
    TradeReviewNotes notes = call(facts);
    budget.settle(notes.call());
    return notes;
  }

  /** Sends the facts and reads the answer. */
  private TradeReviewNotes call(String facts) {
    long started = clock.millis();
    try {
      StructuredMessage<ClaudeTradeReview> message = client.beta().messages().create(params(facts));
      guard.reset();
      AiCallInfo call =
          new AiCallInfo(
              message.model().asString(),
              message.usage().inputTokens(),
              message.usage().outputTokens(),
              clock.millis() - started);
      log.info(
          "Claude reviewed a closed trade in {} ms ({} in / {} out tokens, model {})",
          call.latencyMillis(),
          call.inputTokens(),
          call.outputTokens(),
          call.model());
      Optional<BetaStopReason> stop = message.stopReason();
      if (stop.isPresent()
          && (stop.get().equals(BetaStopReason.REFUSAL)
              || stop.get().equals(BetaStopReason.MAX_TOKENS))) {
        return TradeReviewNotes.unavailable("The AI's review was cut off or declined", call);
      }
      return toNotes(
          message.content().stream()
              .flatMap(block -> block.text().stream())
              .map(text -> text.text())
              .findFirst()
              .orElse(null),
          call);
    } catch (RuntimeException e) {
      String detail = "The AI could not be reached";
      if (e instanceof com.anthropic.errors.AnthropicServiceException error
          && error.statusCode() == 400) {
        detail = guard.rejected(error, clock.instant());
      } else {
        guard.reset();
      }
      log.warn("Trade review unavailable: {} ({})", detail, e.getClass().getSimpleName());
      return TradeReviewNotes.unavailable(
          detail, new AiCallInfo(settings.model(), 0, 0, clock.millis() - started));
    }
  }

  /** Converts the answer; one with a missing part counts as none. */
  static TradeReviewNotes toNotes(ClaudeTradeReview answer, AiCallInfo call) {
    if (answer == null
        || answer.cause() == null
        || blank(answer.wentRight())
        || blank(answer.wentWrong())
        || blank(answer.lesson())) {
      return TradeReviewNotes.unavailable("The AI's review was incomplete", call);
    }
    return new TradeReviewNotes(
        clip(answer.wentRight()),
        clip(answer.wentWrong()),
        answer.cause(),
        clip(answer.lesson()),
        call,
        null);
  }

  /** Builds the request: the fixed instructions, then this trade's facts. */
  StructuredMessageCreateParams<ClaudeTradeReview> params(String facts) {
    return MessageCreateParams.builder()
        .model(settings.model())
        .maxTokens(settings.maxTokens())
        .system(SYSTEM_PROMPT)
        .addUserMessage(facts.strip())
        .outputConfig(
            StructuredOutputConfig.<ClaudeTradeReview>builder()
                .format(ClaudeTradeReview.class, JsonSchemaLocalValidation.YES)
                .effort(BetaOutputConfig.Effort.of(settings.effort().toLowerCase(Locale.ROOT)))
                .build())
        .fallbacksDefault()
        .addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01)
        .build();
  }

  private static boolean blank(String text) {
    return text == null || text.isBlank();
  }

  /** One line, cut when overly long. */
  private static String clip(String text) {
    String line = text.replaceAll("\\s+", " ").strip();
    return line.length() <= MAX_TEXT ? line : line.substring(0, MAX_TEXT - 1) + "…";
  }
}
