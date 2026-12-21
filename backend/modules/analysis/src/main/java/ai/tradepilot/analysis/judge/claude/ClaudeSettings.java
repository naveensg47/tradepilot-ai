package ai.tradepilot.analysis.judge.claude;

import java.math.BigDecimal;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Claude API settings, bound from {@code tradepilot.analysis.ai.*}. The key comes only from the
 * environment or the git-ignored {@code .env} ({@code ANTHROPIC_API_KEY}, see
 * docs/setup/credentials.md). Without a key the judge is off and every setup is skipped with the
 * reason {@code AI_DISABLED}, so the rest of the pipeline still runs locally.
 *
 * @param apiKey Claude API key; blank turns the AI off
 * @param model model id
 * @param effort how hard the model thinks: low, medium, high, xhigh or max
 * @param maxTokens output token ceiling per call, thinking included
 * @param timeout per-call timeout
 * @param maxCallsPerDay guard against runaway loops: calls allowed per UTC day, all instruments
 * @param maxDollarsPerDay cost cap: US dollars Claude may cost per UTC day (ADR-0025)
 * @param inputDollarsPerMillion price of a million prompt tokens for {@code model}
 * @param outputDollarsPerMillion price of a million answer tokens (thinking included)
 * @param estimatedDollarsPerCall expected cost of a call before the day's first real one
 */
@ConfigurationProperties("tradepilot.analysis.ai")
public record ClaudeSettings(
    @DefaultValue("") String apiKey,
    @DefaultValue("claude-opus-5-5") String model,
    @DefaultValue("medium") String effort,
    @DefaultValue("8000") long maxTokens,
    @DefaultValue("90s") Duration timeout,
    @DefaultValue("300") int maxCallsPerDay,
    @DefaultValue("5") BigDecimal maxDollarsPerDay,
    @DefaultValue("4") BigDecimal inputDollarsPerMillion,
    @DefaultValue("20") BigDecimal outputDollarsPerMillion,
    @DefaultValue("0.04") BigDecimal estimatedDollarsPerCall) {

  public ClaudeSettings {
    model = model == null ? "" : model.strip();
    effort = effort == null ? "" : effort.strip();
  }

  RequestGuard guard() {
    return new RequestGuard(model, effort, maxTokens);
  }

  /** Returns {@code true} when a key is configured. */
  public boolean enabled() {
    return apiKey != null && !apiKey.isBlank();
  }

  /** Hides the key when the settings are logged or printed. */
  @Override
  public String toString() {
    return ("ClaudeSettings[model=%s, effort=%s, maxTokens=%d, timeout=%s, maxCallsPerDay=%d,"
            + " maxDollarsPerDay=%s, key=%s]")
        .formatted(
            model,
            effort,
            maxTokens,
            timeout,
            maxCallsPerDay,
            maxDollarsPerDay.toPlainString(),
            enabled() ? "set" : "missing");
  }
}
