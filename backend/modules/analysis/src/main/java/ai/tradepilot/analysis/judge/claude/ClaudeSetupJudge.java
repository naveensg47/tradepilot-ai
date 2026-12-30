package ai.tradepilot.analysis.judge.claude;

import ai.tradepilot.analysis.judge.AiCallInfo;
import ai.tradepilot.analysis.judge.AiTradePlan;
import ai.tradepilot.analysis.judge.JudgeResult;
import ai.tradepilot.analysis.judge.ReadyTrade;
import ai.tradepilot.analysis.judge.SetupJudge;
import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.judge.SetupRequest;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.analysis.levels.LevelBehaviour;
import ai.tradepilot.analysis.levels.LevelCall;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.TradingStyle;
import com.anthropic.client.AnthropicClient;
import com.anthropic.client.okhttp.AnthropicOkHttpClient;
import com.anthropic.core.JsonSchemaLocalValidation;
import com.anthropic.errors.AnthropicIoException;
import com.anthropic.errors.AnthropicServiceException;
import com.anthropic.errors.RateLimitException;
import com.anthropic.errors.UnauthorizedException;
import com.anthropic.models.beta.AnthropicBeta;
import com.anthropic.models.beta.messages.BetaCacheControlEphemeral;
import com.anthropic.models.beta.messages.BetaOutputConfig;
import com.anthropic.models.beta.messages.BetaStopReason;
import com.anthropic.models.beta.messages.BetaTextBlockParam;
import com.anthropic.models.beta.messages.MessageCreateParams;
import com.anthropic.models.beta.messages.StructuredMessage;
import com.anthropic.models.beta.messages.StructuredMessageCreateParams;
import com.anthropic.models.beta.messages.StructuredOutputConfig;
import jakarta.annotation.PreDestroy;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * {@link SetupJudge} backed by the Claude API (Adapter pattern).
 *
 * <p>One call per instrument per candle close. The answer is constrained to the {@link
 * ClaudeVerdict} JSON schema by the API (structured outputs) and then checked against the business
 * rules in {@link SetupJudgement}. Server-side refusal fallbacks are on, so a rare safety refusal
 * is retried on a fallback model. Any failure (no key, budget used up, network, rate limit,
 * refusal, invalid answer) becomes {@link JudgeResult.Unavailable}: without a valid verdict nothing
 * trades.
 */
@Component
public class ClaudeSetupJudge implements SetupJudge {

  private static final Logger log = LoggerFactory.getLogger(ClaudeSetupJudge.class);

  /** New ready trades kept from one answer (the trade map, ADR-0061). */
  static final int MAX_READY_TRADES = 4;

  private final RequestGuard standardGuard, strongGuard;
  private final ClaudeSettings settings;
  private final StrongModelSettings strong;
  private final PromptCacheSettings cache;
  private final SetupPromptBuilder prompts;
  private final DailyAiBudget budget;
  private final Clock clock;
  private final AnthropicClient client;
  private final AnthropicClient strongClient;

  /**
   * Without the stronger model; used by tests.
   *
   * @param settings model, key and limits
   * @param prompts prompt builder
   * @param budget daily dollar and call caps
   * @param clock time source for latency
   */
  public ClaudeSetupJudge(
      ClaudeSettings settings, SetupPromptBuilder prompts, DailyAiBudget budget, Clock clock) {
    this(settings, StrongModelSettings.off(), PromptCacheSettings.off(), prompts, budget, clock);
  }

  /**
   * @param settings model, key and limits
   * @param strong the stronger model for key moments (ADR-0045)
   * @param prompts prompt builder
   * @param budget daily dollar and call caps
   * @param clock time source for latency
   */
  public ClaudeSetupJudge(
      ClaudeSettings settings,
      StrongModelSettings strong,
      SetupPromptBuilder prompts,
      DailyAiBudget budget,
      Clock clock) {
    this(settings, strong, PromptCacheSettings.off(), prompts, budget, clock);
  }

  /**
   * @param settings model, key and limits
   * @param strong the stronger model for key moments (ADR-0045)
   * @param cache prompt caching of the system prompt (ADR-0059)
   * @param prompts prompt builder
   * @param budget daily dollar and call caps
   * @param clock time source for latency
   */
  @Autowired
  public ClaudeSetupJudge(
      ClaudeSettings settings,
      StrongModelSettings strong,
      PromptCacheSettings cache,
      SetupPromptBuilder prompts,
      DailyAiBudget budget,
      Clock clock) {
    standardGuard = settings.guard();
    strongGuard = new RequestGuard(strong.model(), strong.effort(), strong.maxTokens());
    this.settings = settings;
    this.strong = strong;
    this.cache = cache;
    this.prompts = prompts;
    this.clock = clock;
    this.budget = budget;
    this.client =
        settings.enabled()
            ? AnthropicOkHttpClient.builder()
                .apiKey(settings.apiKey())
                .timeout(settings.timeout())
                .maxRetries(2)
                .build()
            : null;
    this.strongClient =
        settings.enabled() && strong.enabled()
            ? AnthropicOkHttpClient.builder()
                .apiKey(settings.apiKey())
                .timeout(strong.timeout())
                .maxRetries(2)
                .build()
            : null;
    if (client == null) {
      log.warn(
          "ANTHROPIC_API_KEY is not set: the AI setup judge is off and every setup will be skipped"
              + " (docs/setup/credentials.md)");
    } else {
      log.info("AI setup judge ready: {}", settings);
    }
  }

  /** {@inheritDoc} */
  @Override
  public JudgeResult judge(SetupRequest request) {
    JudgeTrace trace = new JudgeTrace();
    var prompt = new InvocationPrompt(request);
    JudgeResult result = judge(request, trace, prompt);
    if (log.isInfoEnabled()) log.info("{}", trace.summary(request, result));
    return prompt.attach(result);
  }

  private JudgeResult judge(SetupRequest request, JudgeTrace trace, InvocationPrompt prompt) {
    if (client == null) {
      return new JudgeResult.Unavailable(
          "AI_DISABLED", "No Claude API key configured (ANTHROPIC_API_KEY)", null);
    }
    Optional<String> moment =
        strongClient == null ? Optional.empty() : KeyMoment.of(request, clock.instant(), strong);
    if (moment.isPresent()
        && strongGuard.blocked(clock.instant()) == null
        && budget.tryReserveStrong()) {
      log.info(
          "Key moment on {} ({}): asking the stronger model {}",
          request.symbol(),
          moment.get(),
          strong.model());
      JudgeResult result = trace.attempt(true, () -> call(prompt, true));
      budget.settle(callOf(result), true);
      if (result instanceof JudgeResult.Judged) {
        return result;
      }
      log.warn("Stronger model unavailable for {}; asking {}", request.symbol(), settings.model());
    }
    String blocked = standardGuard.blocked(clock.instant());
    if (blocked != null) return new JudgeResult.Unavailable("AI_REQUEST_BLOCKED", blocked, null);
    Optional<String> refused = budget.tryReserve();
    if (refused.isPresent()) {
      log.warn("{}; skipping {}", refused.get(), request.symbol());
      return new JudgeResult.Unavailable("AI_BUDGET_EXHAUSTED", refused.get(), null);
    }
    JudgeResult result = trace.attempt(false, () -> call(prompt, false));
    budget.settle(callOf(result));
    return result;
  }

  /** The call facts of a result. */
  private static AiCallInfo callOf(JudgeResult result) {
    return switch (result) {
      case JudgeResult.Judged j -> j.call();
      case JudgeResult.Unavailable u -> u.call();
    };
  }

  /** Sends the request to Claude (the usual or the stronger model) and interprets the answer. */
  private JudgeResult call(InvocationPrompt prompt, boolean useStrong) {
    long started = clock.millis();
    RequestGuard guard = useStrong ? strongGuard : standardGuard;
    String requested = useStrong ? strong.model() : settings.model();
    try {
      if (useStrong) prompt.strongStarted = started;
      else prompt.standardStarted = started;
      StructuredMessage<ClaudeVerdict> message =
          (useStrong ? strongClient : client).beta().messages().create(prompt.params(useStrong));
      guard.reset();
      long uncached = message.usage().inputTokens();
      long written = message.usage().cacheCreationInputTokens().orElse(0L);
      long cached = message.usage().cacheReadInputTokens().orElse(0L);
      AiCallInfo call =
          new AiCallInfo(
              message.model().asString(),
              cacheFor(useStrong).inputEquivalent(uncached, written, cached),
              message.usage().outputTokens(),
              clock.millis() - started);
      log.info(
          "Claude judged {} in {} ms ({} in, {} cache write, {} cache read = {} billed-equivalent"
              + " in / {} out tokens, model {})",
          prompt.request.symbol(),
          call.latencyMillis(),
          uncached,
          written,
          cached,
          call.inputTokens(),
          call.outputTokens(),
          call.model());
      if (useStrong) prompt.strongAnswer = call.model();
      else prompt.standardAnswer = call.model();
      return interpret(message, call);
    } catch (AnthropicServiceException e) {
      if (e.statusCode() == 400)
        return failure("AI_ERROR", guard.rejected(e, clock.instant()), started, requested);
      guard.reset();
      if (e instanceof RateLimitException)
        return failure("AI_RATE_LIMITED", "Claude API rate limit", started, requested);
      if (e instanceof UnauthorizedException)
        return failure("AI_AUTH_FAILED", "Claude API key rejected", started, requested);
      return failure("AI_ERROR", "Claude API error " + e.statusCode(), started, requested);
    } catch (AnthropicIoException e) {
      guard.reset();
      return failure("AI_UNREACHABLE", "Claude API unreachable", started, requested);
    } catch (RuntimeException e) {
      guard.reset();
      return failure(
          "AI_INVALID_OUTPUT", "Could not prepare or read Claude's answer", started, requested);
    }
  }

  /**
   * Owned by one synchronous judgment. Render inside the reserved attempt so disabled and refused
   * calls never assemble private context. Only a successful render is reused. Model settings,
   * system cache policy and output limits remain specific to each attempt.
   */
  final class InvocationPrompt {
    private final SetupRequest request;
    private String message;
    private long strongStarted;
    private long standardStarted;
    private String strongAnswer;
    private String standardAnswer;
    private StructuredMessageCreateParams<ClaudeVerdict> strongRequest;
    private StructuredMessageCreateParams<ClaudeVerdict> standardRequest;

    /** Snapshot only after the budget is settled and all routing decisions have finished. */
    JudgeResult attach(JudgeResult result) {
      if (strongRequest == null && standardRequest == null) return result;
      try {
        var capture = new ReplayEnvelope(request);
        if (strongRequest != null)
          capture.add("strong", strongRequest, strongStarted, strongAnswer);
        if (standardRequest != null)
          capture.add("standard", standardRequest, standardStarted, standardAnswer);
        return result.withReplay(capture.finish(result));
      } catch (Exception ignored) {
        log.warn("Setup replay capture unavailable");
        return result;
      }
    }

    InvocationPrompt(SetupRequest request) {
      this.request = request;
    }

    StructuredMessageCreateParams<ClaudeVerdict> params(boolean useStrong) {
      if (message == null) {
        String rendered = prompts.userMessage(request);
        if (rendered == null || rendered.isBlank())
          throw new IllegalArgumentException("Missing AI request");
        message = rendered;
      }
      var params =
          MessageCreateParams.builder()
              .model(useStrong ? strong.model() : settings.model())
              .maxTokens(useStrong ? strong.maxTokens() : settings.maxTokens())
              .systemOfBetaTextBlockParams(List.of(systemBlock(useStrong)))
              .addUserMessage(message)
              .outputConfig(
                  StructuredOutputConfig.<ClaudeVerdict>builder()
                      .format(ClaudeVerdict.class, JsonSchemaLocalValidation.YES)
                      .effort(useStrong ? effortOf(strong.effort()) : effort())
                      .build())
              .fallbacksDefault()
              .addBeta(AnthropicBeta.SERVER_SIDE_FALLBACK_2026_07_01)
              .build();
      if (useStrong) strongRequest = params;
      else standardRequest = params;
      return params;
    }
  }

  /**
   * The fixed system prompt as one block, marked for caching (ADR-0059). Caches are per model. The
   * stronger model's calls come in clusters within the hour, so it caches too (ADR-0128).
   */
  private BetaTextBlockParam systemBlock(boolean useStrong) {
    BetaTextBlockParam.Builder block = BetaTextBlockParam.builder().text(prompts.systemPrompt());
    PromptCacheSettings cache = cacheFor(useStrong);
    if (cache.enabled()) {
      block.cacheControl(
          BetaCacheControlEphemeral.builder()
              .ttl(
                  cache.oneHour()
                      ? BetaCacheControlEphemeral.Ttl.TTL_1H
                      : BetaCacheControlEphemeral.Ttl.TTL_5M)
              .build());
    }
    return block.build();
  }

  /** The cache prices that apply to an answer from the usual or the stronger model. */
  private PromptCacheSettings cacheFor(boolean useStrong) {
    return useStrong ? cache.forStrongModel() : cache;
  }

  /** Maps the configured effort name to the SDK value. */
  private BetaOutputConfig.Effort effort() {
    return effortOf(settings.effort());
  }

  /** Maps an effort name to the SDK value. */
  private static BetaOutputConfig.Effort effortOf(String name) {
    return BetaOutputConfig.Effort.of(name.toLowerCase(Locale.ROOT));
  }

  /** Checks the stop reason and turns the structured answer into a validated judgement. */
  private JudgeResult interpret(StructuredMessage<ClaudeVerdict> message, AiCallInfo call) {
    Optional<BetaStopReason> stop = message.stopReason();
    if (stop.isPresent() && stop.get().equals(BetaStopReason.REFUSAL)) {
      log.warn("Claude declined to judge: {}", message.stopDetails());
      return new JudgeResult.Unavailable("AI_REFUSED", "Claude declined to answer", call);
    }
    if (stop.isPresent() && stop.get().equals(BetaStopReason.MAX_TOKENS)) {
      log.warn("Claude answer cut off at {} tokens", settings.maxTokens());
      return new JudgeResult.Unavailable(
          "AI_INVALID_OUTPUT", "Answer cut off at the token limit", call);
    }
    Optional<ClaudeVerdict> verdict =
        message.content().stream()
            .flatMap(block -> block.text().stream())
            .map(text -> text.text())
            .findFirst();
    if (verdict.isEmpty()) {
      return new JudgeResult.Unavailable("AI_INVALID_OUTPUT", "Answer had no JSON verdict", call);
    }
    try {
      return new JudgeResult.Judged(toJudgement(verdict.get()), call);
    } catch (IllegalArgumentException | NullPointerException e) {
      log.warn("Claude verdict broke a business rule: {} ({})", e.getMessage(), verdict.get());
      return new JudgeResult.Unavailable("AI_INVALID_OUTPUT", e.getMessage(), call);
    }
  }

  /**
   * Converts the API answer into the domain verdict; the {@link SetupJudgement} constructor rejects
   * inconsistent answers (for example TRADE without a direction).
   *
   * @param verdict Claude's structured answer
   * @return the validated judgement
   * @throws IllegalArgumentException when the answer breaks a rule
   */
  static SetupJudgement toJudgement(ClaudeVerdict verdict) {
    boolean trade = verdict.decision() == ClaudeVerdict.Decision.TRADE;
    Direction direction =
        switch (verdict.direction()) {
          case LONG -> Direction.LONG;
          case SHORT -> Direction.SHORT;
          case NONE -> null;
        };
    SetupType type = SetupType.valueOf(verdict.setupType().name());
    int conviction = trade ? verdict.conviction() : Math.max(1, Math.min(5, verdict.conviction()));
    List<String> factors =
        verdict.keyFactors() == null
            ? List.of()
            : verdict.keyFactors().stream().limit(5).map(f -> clip(f, 200)).toList();
    return new SetupJudgement(
        trade,
        direction,
        trade ? type : SetupType.NONE,
        conviction,
        clip(verdict.invalidation(), 500),
        clip(verdict.reasoning(), 1500),
        factors,
        verdict.summary() == null ? null : clip(verdict.summary(), 250),
        trade ? planOf(verdict) : null,
        readyOf(verdict),
        verdict.cancelReadyTrades() == null
            ? List.of()
            : verdict.cancelReadyTrades().stream()
                .filter(java.util.Objects::nonNull)
                .distinct()
                .limit(MAX_READY_TRADES * 2L)
                .toList(),
        levelCallsOf(verdict));
  }

  /**
   * The AI's calls on the nearest levels (prompt v16, ADR-0122). A call without usable prices, or a
   * second one for the same side, is dropped with a log line instead of failing the verdict.
   */
  private static List<LevelCall> levelCallsOf(ClaudeVerdict verdict) {
    if (verdict.levelCalls() == null) {
      return List.of();
    }
    List<LevelCall> calls = new java.util.ArrayList<>(2);
    for (ClaudeVerdict.Level l : verdict.levelCalls()) {
      try {
        LevelCall call =
            new LevelCall(
                l.levelPrice(),
                LevelBehaviour.valueOf(l.expect().name()),
                l.targetPrice(),
                clip(l.reason(), 300));
        if (calls.stream().noneMatch(c -> c.fromBelow() == call.fromBelow())) {
          calls.add(call);
        }
      } catch (IllegalArgumentException | NullPointerException e) {
        log.info("Dropped an unusable level call from Claude: {} ({})", e.getMessage(), l);
      }
    }
    return List.copyOf(calls);
  }

  /**
   * The ready trades (prompt v7, ADR-0039); an inconsistent one (wrong side, missing prices) is
   * dropped with a log line instead of failing the whole verdict. At most {@value
   * #MAX_READY_TRADES} are kept (the trade map, ADR-0061).
   */
  private static List<ReadyTrade> readyOf(ClaudeVerdict verdict) {
    if (verdict.readyTrades() == null) {
      return List.of();
    }
    List<ReadyTrade> ready = new java.util.ArrayList<>();
    for (ClaudeVerdict.Ready r : verdict.readyTrades()) {
      if (ready.size() == MAX_READY_TRADES) {
        break;
      }
      try {
        ready.add(
            new ReadyTrade(
                switch (r.direction()) {
                  case LONG -> Direction.LONG;
                  case SHORT -> Direction.SHORT;
                  case NONE -> throw new IllegalArgumentException("no direction");
                },
                SetupType.valueOf(r.setupType().name()),
                r.conviction(),
                r.triggerPrice(),
                r.stopPrice(),
                r.target1Price(),
                r.target2Price(),
                r.target3Price(),
                Math.min(r.validMinutes(), maxValidMinutes(styleOf(r.tradeType()))),
                clip(r.reason(), 300),
                styleOf(r.tradeType())));
      } catch (IllegalArgumentException | NullPointerException e) {
        log.info("Dropped an inconsistent ready trade from Claude: {} ({})", e.getMessage(), r);
      }
    }
    return List.copyOf(ready);
  }

  /**
   * The AI's own prices (prompt v6), or {@code null} when it gave no stop or first target; code
   * checks the prices before anything trades (ADR-0037).
   */
  private static AiTradePlan planOf(ClaudeVerdict verdict) {
    if (!(verdict.stopPrice() > 0) || !(verdict.target1Price() > 0)) {
      return null;
    }
    return new AiTradePlan(
        verdict.stopPrice(),
        verdict.target1Price(),
        verdict.target2Price(),
        verdict.target3Price(),
        styleOf(verdict.tradeType()));
  }

  /**
   * The trading style for Claude's trade type (ADR-0114), or {@code null} when it gave none, which
   * means the instrument's own style.
   *
   * @param type the trade type from the answer, possibly {@code null}
   * @return the style, or {@code null}
   */
  static TradingStyle styleOf(ClaudeVerdict.TradeType type) {
    return type == null ? null : TradingStyle.valueOf(type.name());
  }

  /**
   * How long a ready trade may wait at most, by trade type (ADR-0114): two hours for a scalp (and
   * when no type was given), four for an intraday trade, eight for a swing, whose levels are hours
   * apart.
   *
   * @param style the trade type, or {@code null}
   * @return minutes
   */
  static int maxValidMinutes(TradingStyle style) {
    if (style == null) {
      return 120;
    }
    return switch (style) {
      case SCALP -> 120;
      case INTRADAY -> 240;
      case SWING -> 480;
    };
  }

  /** Classifies a rejected request without retaining provider text. */
  static String rejectDetail(String message) {
    // Only fixed labels leave this boundary. Never persist an echoed prompt or account detail.
    String text = message == null ? "" : message.toLowerCase(java.util.Locale.ROOT);
    String prefix = "Claude API error 400";
    if (text.contains("credit balance")
        || text.contains("insufficient credits")
        || text.contains("billing")) return prefix + " (billing)";
    if (text.contains("prompt is too long")
        || text.contains("context length")
        || text.contains("too many input tokens")) return prefix + " (input length)";
    if (text.contains("output_config")
        || text.contains("json_schema")
        || text.contains("output_format")) return prefix + " (output schema)";
    if (text.contains("max_tokens")) return prefix + " (token limit)";
    if (text.contains("invalid model") || text.contains("model is not supported"))
      return prefix + " (model)";
    return prefix;
  }

  private JudgeResult failure(String code, String detail, long started, String requested) {
    long latency = clock.millis() - started;
    log.error("Claude call failed after {} ms ({}): {}", latency, code, detail);
    return new JudgeResult.Unavailable(code, detail, new AiCallInfo(requested, 0, 0, latency));
  }

  /** Cuts overly long model text so storage and UI stay tidy. */
  private static String clip(String text, int max) {
    if (text == null) {
      return "";
    }
    return text.length() <= max ? text : text.substring(0, max - 1) + "…";
  }

  /** Releases the HTTP client's threads and connections on shutdown. */
  @PreDestroy
  void close() {
    if (client != null) {
      client.close();
    }
    if (strongClient != null) {
      strongClient.close();
    }
  }

  /** Returns the configured per-call timeout, for diagnostics. */
  Duration timeout() {
    return settings.timeout();
  }
}
