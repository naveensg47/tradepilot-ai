package ai.tradepilot.analysis.judge.claude;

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
 * @param maxCallsPerDay cost guard: calls allowed per UTC day across all instruments
 */
@ConfigurationProperties("tradepilot.analysis.ai")
public record ClaudeSettings(
    @DefaultValue("") String apiKey,
    @DefaultValue("claude-opus-5-5") String model,
    @DefaultValue("medium") String effort,
    @DefaultValue("8000") long maxTokens,
    @DefaultValue("90s") Duration timeout,
    @DefaultValue("60") int maxCallsPerDay) {

  /** Returns {@code true} when a key is configured. */
  public boolean enabled() {
    return apiKey != null && !apiKey.isBlank();
  }

  /** Hides the key when the settings are logged or printed. */
  @Override
  public String toString() {
    return "ClaudeSettings[model=%s, effort=%s, maxTokens=%d, timeout=%s, maxCallsPerDay=%d, key=%s]"
        .formatted(
            model, effort, maxTokens, timeout, maxCallsPerDay, enabled() ? "set" : "missing");
  }
}
