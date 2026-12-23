package ai.tradepilot.analysis.judge.claude;

import java.math.BigDecimal;
import java.math.RoundingMode;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Prompt caching of the setup judge's fixed system prompt (ADR-0059), under {@code
 * tradepilot.analysis.ai.cache}.
 *
 * <p>Every read sends the same system prompt (about 2,300 tokens). Cached, Claude bills it at a
 * small fraction of the input price after the first call. Reads come every 15 minutes, longer than
 * the default 5-minute cache life, so the 1-hour life is used; each read refreshes it.
 *
 * @param enabled mark the system prompt for caching on the usual model
 * @param oneHour {@code true} for the 1-hour cache life, {@code false} for 5 minutes
 * @param readMultiple price of a cached token as a share of the input price (0.05 on {@code
 *     claude-opus-5-5}; change it with the model)
 * @param strongReadMultiple the same share for the stronger model (0.025 on {@code
 *     claude-fable-5-2}); 0 leaves that model uncached
 */
@ConfigurationProperties("tradepilot.analysis.ai.cache")
public record PromptCacheSettings(
    @DefaultValue("true") boolean enabled,
    @DefaultValue("true") boolean oneHour,
    @DefaultValue("0.05") BigDecimal readMultiple,
    @DefaultValue("0.025") BigDecimal strongReadMultiple) {

  /** Rejects a price share outside 0 to 1. */
  public PromptCacheSettings {
    if (strongReadMultiple == null
        || strongReadMultiple.signum() < 0
        || strongReadMultiple.compareTo(BigDecimal.ONE) > 0) {
      throw new IllegalArgumentException("ai.cache.strong-read-multiple must be between 0 and 1");
    }
  }

  /**
   * The same cache at the stronger model's prices (ADR-0128).
   *
   * @return the settings; off when {@link #strongReadMultiple()} is 0
   */
  public PromptCacheSettings forStrongModel() {
    return new PromptCacheSettings(
        enabled && strongReadMultiple.signum() > 0,
        oneHour,
        strongReadMultiple,
        strongReadMultiple);
  }

  /**
   * Price of writing a token to the cache as a share of the input price: 2 for 1 hour, 1.25 for 5
   * minutes.
   */
  public BigDecimal writeMultiple() {
    return oneHour ? new BigDecimal("2") : new BigDecimal("1.25");
  }

  /** Caching off, for tests. */
  public static PromptCacheSettings off() {
    return new PromptCacheSettings(false, true, new BigDecimal("0.05"), BigDecimal.ZERO);
  }

  /**
   * Turns a call's token counts into what it costs in plain input tokens, so the daily dollar cap
   * and the stored history keep pricing every call with one input rate.
   *
   * @param uncached input tokens billed at the normal rate
   * @param cacheWrite tokens written to the cache
   * @param cacheRead tokens read from the cache
   * @return the input-token equivalent, rounded up
   */
  public long inputEquivalent(long uncached, long cacheWrite, long cacheRead) {
    BigDecimal total =
        BigDecimal.valueOf(uncached)
            .add(writeMultiple().multiply(BigDecimal.valueOf(cacheWrite)))
            .add(readMultiple.multiply(BigDecimal.valueOf(cacheRead)));
    return total.setScale(0, RoundingMode.CEILING).longValueExact();
  }
}
