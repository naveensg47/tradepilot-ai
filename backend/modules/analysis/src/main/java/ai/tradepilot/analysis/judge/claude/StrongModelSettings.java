package ai.tradepilot.analysis.judge.claude;

import java.math.BigDecimal;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * The stronger model for key moments (ADR-0045), bound from {@code
 * tradepilot.analysis.ai.strong.*}. Routine reads stay on {@code tradepilot.analysis.ai.model}; a
 * read near a high-impact news event or on a breakout goes to this model, inside the same daily
 * dollar cap.
 *
 * @param enabled use the stronger model at key moments; off keeps every read on the usual model
 * @param model the stronger model's id
 * @param effort how hard it thinks
 * @param maxTokens output token ceiling per call, thinking included
 * @param timeout per-call timeout (the stronger model can think longer)
 * @param inputDollarsPerMillion its price per million prompt tokens
 * @param outputDollarsPerMillion its price per million answer tokens
 * @param estimatedDollarsPerCall expected cost of one of its calls before the day's first real one
 * @param maxShare share of the daily dollar cap the stronger model may use, so routine reads keep
 *     the rest
 * @param newsWindow a scheduled high-impact event this close (before or after) makes a key moment
 * @param bigCandleAtr a last candle at least this many average ranges tall makes a key moment
 */
@ConfigurationProperties("tradepilot.analysis.ai.strong")
public record StrongModelSettings(
    @DefaultValue("true") boolean enabled,
    @DefaultValue("claude-fable-5-2") String model,
    @DefaultValue("high") String effort,
    @DefaultValue("16000") long maxTokens,
    @DefaultValue("180s") Duration timeout,
    @DefaultValue("8") BigDecimal inputDollarsPerMillion,
    @DefaultValue("40") BigDecimal outputDollarsPerMillion,
    @DefaultValue("0.15") BigDecimal estimatedDollarsPerCall,
    @DefaultValue("0.4") BigDecimal maxShare,
    @DefaultValue("30m") Duration newsWindow,
    @DefaultValue("1.5") double bigCandleAtr) {

  /** Validates the share. */
  public StrongModelSettings {
    model = model == null ? "" : model.strip();
    effort = effort == null ? "" : effort.strip();
    if (maxShare == null || maxShare.signum() < 0 || maxShare.compareTo(BigDecimal.ONE) > 0) {
      throw new IllegalArgumentException("ai.strong.max-share must be between 0 and 1");
    }
  }

  /**
   * The stronger model off, for tests and modules that do not configure it.
   *
   * @return the settings
   */
  public static StrongModelSettings off() {
    return new StrongModelSettings(
        false,
        "claude-fable-5-2",
        "high",
        16000,
        Duration.ofSeconds(180),
        new BigDecimal("8"),
        new BigDecimal("40"),
        new BigDecimal("0.15"),
        BigDecimal.ZERO,
        Duration.ofMinutes(30),
        1.5);
  }

  /**
   * Is this the stronger model? Matches the configured id and dated variants of it.
   *
   * @param answeredBy the model id an answer reports
   * @return {@code true} for the stronger model
   */
  public boolean isStrong(String answeredBy) {
    return enabled && !model.isBlank() && answeredBy != null && answeredBy.startsWith(model);
  }
}
