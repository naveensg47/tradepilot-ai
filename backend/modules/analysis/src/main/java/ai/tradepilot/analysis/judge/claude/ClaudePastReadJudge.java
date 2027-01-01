package ai.tradepilot.analysis.judge.claude;

import ai.tradepilot.analysis.pasttest.InstructionVersion;
import ai.tradepilot.analysis.pasttest.PastAnswer;
import ai.tradepilot.analysis.pasttest.PastQuestion;
import ai.tradepilot.analysis.pasttest.PastReadException;
import ai.tradepilot.analysis.pasttest.PastReadJudge;
import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.JsonSchemaLocalValidation;
import com.anthropic.core.http.StreamResponse;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.models.messages.CacheControlEphemeral;
import com.anthropic.models.messages.Message;
import com.anthropic.models.messages.OutputConfig;
import com.anthropic.models.messages.StopReason;
import com.anthropic.models.messages.StructuredMessage;
import com.anthropic.models.messages.StructuredOutputConfig;
import com.anthropic.models.messages.TextBlockParam;
import com.anthropic.models.messages.Usage;
import com.anthropic.models.messages.batches.BatchCreateParams;
import com.anthropic.models.messages.batches.MessageBatch;
import com.anthropic.models.messages.batches.MessageBatchIndividualResponse;
import com.anthropic.models.messages.batches.MessageBatchResult;
import jakarta.annotation.PreDestroy;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * {@link PastReadJudge} on Claude's Message Batches (ADR-0137): the same model, effort and answer
 * limits as the usual live read, at half the price. It does not touch {@link DailyAiBudget}; the
 * caller stores each group's cost before sending it, and the budget counts it from there.
 */
@Component
public class ClaudePastReadJudge implements PastReadJudge {

  private static final Logger log = LoggerFactory.getLogger(ClaudePastReadJudge.class);
  private static final BigDecimal MILLION = BigDecimal.valueOf(1_000_000);

  /** Batches cost half the usual price. */
  static final BigDecimal BATCH_SHARE = new BigDecimal("0.5");

  /** A cautiously low number of characters per token, so the worst cost is not too small. */
  private static final int CHARS_PER_TOKEN = 2;

  /** Tokens the answer's shape adds to the input, cautiously. */
  private static final int SCHEMA_TOKENS = 4000;

  /** Writing to the 5-minute cache costs this share of the input price. */
  private static final BigDecimal CACHE_WRITE = new BigDecimal("1.25");

  private final ClaudeSettings settings;
  private final PromptCacheSettings cache;
  private final PastReadPrompts prompts;
  private final AnthropicClient client;

  /**
   * @param settings model, key, prices and limits of the usual live read
   * @param cache price of cached input
   * @param prompts the versions of the instructions
   */
  public ClaudePastReadJudge(
      ClaudeSettings settings, PromptCacheSettings cache, PastReadPrompts prompts) {
    this.settings = settings;
    this.cache = cache;
    this.prompts = prompts;
    this.client =
        settings.enabled()
            ? AnthropicOkHttpClient.builder()
                .apiKey(settings.apiKey())
                .timeout(settings.timeout())
                // A repeated "create" could start, and bill, the same group twice.
                .maxRetries(0)
                .build()
            : null;
  }

  /** {@inheritDoc} */
  @Override
  public boolean enabled() {
    return client != null;
  }

  /** {@inheritDoc} */
  @Override
  public String model() {
    return settings.model();
  }

  /** {@inheritDoc} */
  @Override
  public List<InstructionVersion> versions() {
    return prompts.versions();
  }

  /** {@inheritDoc} */
  @Override
  public InstructionVersion signalVersion() {
    return prompts.signalVersion();
  }

  /** {@inheritDoc} */
  @Override
  public InstructionVersion indexDayVersion() {
    return prompts.indexDayVersion();
  }

  /** {@inheritDoc} */
  @Override
  public BigDecimal worstCost(String tag, PastQuestion question) {
    long input =
        (prompts.systemPrompt(tag).length() + prompts.userMessage(tag, question).length())
                / CHARS_PER_TOKEN
            + SCHEMA_TOKENS;
    BigDecimal inputEquivalent = CACHE_WRITE.multiply(BigDecimal.valueOf(input));
    return dollars(inputEquivalent, settings.maxTokens());
  }

  /** {@inheritDoc} */
  @Override
  public String send(String tag, List<PastQuestion> questions) {
    if (client == null) {
      throw new PastReadException("No Claude API key configured", false, null);
    }
    BatchCreateParams params = params(tag, questions);
    try {
      MessageBatch batch = client.messages().batches().create(params);
      log.info(
          "Sent {} past question(s) with {} to {} as {}",
          questions.size(),
          tag,
          settings.model(),
          batch.id());
      return batch.id();
    } catch (AnthropicServiceException e) {
      // Below 500 the provider refused the group; a server error may come after accepting it.
      log.error("Past questions refused: status {}", e.statusCode());
      String detail =
          e.statusCode() == 400
              ? ClaudeSetupJudge.rejectDetail(e.getMessage())
              : "Claude API error " + e.statusCode();
      throw new PastReadException(detail, e.statusCode() >= 500, e);
    } catch (RuntimeException e) {
      log.error("Past questions could not be sent: {}", e.getClass().getSimpleName());
      throw new PastReadException("Claude API unreachable", true, e);
    }
  }

  /**
   * The request for one group.
   *
   * @param tag the version of the instructions
   * @param questions the questions
   * @return the request
   */
  BatchCreateParams params(String tag, List<PastQuestion> questions) {
    TextBlockParam system =
        TextBlockParam.builder()
            .text(prompts.systemPrompt(tag))
            .cacheControl(CacheControlEphemeral.builder().build())
            .build();
    OutputConfig output =
        StructuredOutputConfig.<ClaudePastRead>builder()
            .format(ClaudePastRead.class, JsonSchemaLocalValidation.YES)
            .effort(OutputConfig.Effort.of(settings.effort().toLowerCase(Locale.ROOT)))
            .build()
            .rawOutputConfig();
    BatchCreateParams.Builder batch = BatchCreateParams.builder();
    for (PastQuestion q : questions) {
      batch.addRequest(
          BatchCreateParams.Request.builder()
              .customId(q.key())
              .params(
                  BatchCreateParams.Request.Params.builder()
                      .model(settings.model())
                      .maxTokens(settings.maxTokens())
                      .systemOfTextBlockParams(List.of(system))
                      .addUserMessage(prompts.userMessage(tag, q))
                      .outputConfig(output)
                      .build())
              .build());
    }
    return batch.build();
  }

  /** {@inheritDoc} */
  @Override
  public Optional<List<PastAnswer>> collect(String groupId) {
    if (client == null) {
      throw new PastReadException("No Claude API key configured", false, null);
    }
    try {
      MessageBatch batch = client.messages().batches().retrieve(groupId);
      if (!MessageBatch.ProcessingStatus.ENDED.equals(batch.processingStatus())) {
        log.debug("Past questions {} still {}", groupId, batch.processingStatus());
        return Optional.empty();
      }
      List<PastAnswer> answers = new ArrayList<>();
      try (StreamResponse<MessageBatchIndividualResponse> results =
          client.messages().batches().resultsStreaming(groupId)) {
        results.stream().forEach(r -> answers.add(answer(r.customId(), r.result())));
      }
      log.info("Collected {} past answer(s) of {}", answers.size(), groupId);
      return Optional.of(List.copyOf(answers));
    } catch (RuntimeException e) {
      log.warn("Past answers {} not fetched: {}", groupId, e.getClass().getSimpleName());
      throw new PastReadException("The answers could not be fetched", true, e);
    }
  }

  /** {@inheritDoc} */
  @Override
  public void cancel(String groupId) {
    if (client == null) {
      return;
    }
    try {
      client.messages().batches().cancel(groupId);
      log.info("Asked Claude to stop past questions {}", groupId);
    } catch (RuntimeException e) {
      log.warn("Past questions {} not stopped: {}", groupId, e.getClass().getSimpleName());
    }
  }

  /** Turns one result into an answer; only answered questions are billed. */
  private PastAnswer answer(String key, MessageBatchResult result) {
    if (result.succeeded().isPresent()) {
      return answer(key, result.succeeded().get().message());
    }
    if (result.expired().isPresent() || result.canceled().isPresent()) {
      return PastAnswer.unusable(key, "Not answered in time", true, BigDecimal.ZERO);
    }
    return PastAnswer.unusable(key, "The AI service failed", false, BigDecimal.ZERO);
  }

  /**
   * Reads one finished message.
   *
   * @param key the question's key
   * @param message Claude's message
   * @return the answer, unusable when it was refused, cut off or broke a rule
   */
  PastAnswer answer(String key, Message message) {
    BigDecimal cost = cost(message.usage());
    StopReason stop = message.stopReason().orElse(null);
    if (!StopReason.END_TURN.equals(stop)) {
      log.info("Past answer {} not usable: stopped with {}", key, stop);
      return PastAnswer.unusable(key, "The AI gave no complete answer", false, cost);
    }
    try {
      ClaudePastRead read =
          new StructuredMessage<>(ClaudePastRead.class, message)
              .content().stream()
                  .flatMap(block -> block.text().stream())
                  .map(text -> text.text())
                  .findFirst()
                  .orElseThrow(() -> new IllegalArgumentException("no answer text"));
      int chance = read.chanceHigherPct();
      if (chance < 0 || chance > 100) {
        throw new IllegalArgumentException("chance must be 0-100, was " + chance);
      }
      return new PastAnswer(
          key, ClaudeSetupJudge.toJudgement(read.read()), chance, null, false, cost);
    } catch (RuntimeException e) {
      log.info("Past answer {} broke a rule: {}", key, e.getMessage());
      return PastAnswer.unusable(key, "The AI's answer broke a rule", false, cost);
    }
  }

  /** What a message cost at the batch price. */
  private BigDecimal cost(Usage usage) {
    BigDecimal input =
        BigDecimal.valueOf(usage.inputTokens())
            .add(
                CACHE_WRITE.multiply(
                    BigDecimal.valueOf(usage.cacheCreationInputTokens().orElse(0L))))
            .add(
                cache
                    .readMultiple()
                    .multiply(BigDecimal.valueOf(usage.cacheReadInputTokens().orElse(0L))));
    return dollars(input, usage.outputTokens());
  }

  /** Dollars for tokens at the batch price, rounded up. */
  private BigDecimal dollars(BigDecimal input, long output) {
    return input
        .multiply(settings.inputDollarsPerMillion())
        .add(BigDecimal.valueOf(output).multiply(settings.outputDollarsPerMillion()))
        .multiply(BATCH_SHARE)
        .divide(MILLION, 6, RoundingMode.CEILING);
  }

  /** Releases the HTTP client on shutdown. */
  @PreDestroy
  void close() {
    if (client != null) {
      client.close();
    }
  }
}
