package ai.tradepilot.context.stories;

import java.time.Duration;
import java.util.Set;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * How big stories are found, under {@code tradepilot.context.news-stories} (ADR-0212).
 *
 * @param shockWords a headline counts only with one of these words
 * @param commonWords words that are never a topic, because every market headline has them
 * @param minPublishers fewer publishers than this is not a big story
 * @param maxAge older headlines are dropped; longer than a holiday weekend
 * @param forAi stories given to every AI read
 */
@ConfigurationProperties("tradepilot.context.news-stories")
public record NewsStorySettings(
    Set<String> shockWords,
    Set<String> commonWords,
    @DefaultValue("4") int minPublishers,
    @DefaultValue("96h") Duration maxAge,
    @DefaultValue("2") int forAi) {

  /** Fills empty sets so callers never see {@code null}. */
  public NewsStorySettings {
    shockWords = shockWords == null ? Set.of() : Set.copyOf(shockWords);
    commonWords = commonWords == null ? Set.of() : Set.copyOf(commonWords);
  }
}
