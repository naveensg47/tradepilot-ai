package ai.tradepilot.signal.ask;

import java.math.BigDecimal;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of "Ask the AI", bound from {@code tradepilot.signal.ask.*} (ADR-0125).
 *
 * @param enabled {@code false} hides the box and refuses questions
 * @param maxDollarsPerDay what questions may cost per UTC day, inside the daily AI cap, so a long
 *     conversation cannot use up the money the market reads need
 * @param estimatedDollarsPerQuestion expected cost before the day's first question
 * @param followUpFor how long an earlier question still belongs to the conversation
 * @param followUps how many earlier questions are sent along
 */
@ConfigurationProperties("tradepilot.signal.ask")
public record AskSettings(
    @DefaultValue("true") boolean enabled,
    @DefaultValue("0.50") BigDecimal maxDollarsPerDay,
    @DefaultValue("0.03") BigDecimal estimatedDollarsPerQuestion,
    @DefaultValue("1h") Duration followUpFor,
    @DefaultValue("3") int followUps) {

  /** Validates the settings at startup. */
  public AskSettings {
    if (maxDollarsPerDay.signum() < 0
        || estimatedDollarsPerQuestion.signum() <= 0
        || followUpFor.isNegative()
        || followUps < 0) {
      throw new IllegalArgumentException(
          "ask needs max-dollars-per-day >= 0, estimated-dollars-per-question > 0,"
              + " follow-up-for >= 0 and follow-ups >= 0");
    }
  }
}
