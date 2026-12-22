package ai.tradepilot.signal.levelcalls;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of the level judgement, bound from {@code tradepilot.signal.level-outlook.*} (ADR-0122).
 *
 * @param enabled {@code false} leaves the level facts out of the AI's read
 * @param habitDays days of 15 minute candles the habits are counted over
 * @param habitsEvery how long counted habits are reused
 * @param scoreDays days of level calls that are scored and shown to the AI
 */
@ConfigurationProperties("tradepilot.signal.level-outlook")
public record LevelOutlookSettings(
    @DefaultValue("true") boolean enabled,
    @DefaultValue("60") int habitDays,
    @DefaultValue("6h") Duration habitsEvery,
    @DefaultValue("7") int scoreDays) {

  /** Validates the settings at startup. */
  public LevelOutlookSettings {
    if (habitDays < 20 || scoreDays < 1 || habitsEvery.isNegative()) {
      throw new IllegalArgumentException(
          "level-outlook needs habit-days >= 20, score-days >= 1 and habits-every >= 0");
    }
  }
}
