package ai.tradepilot.api.insights;

import ai.tradepilot.analysis.judge.ReadyTrade;
import ai.tradepilot.signal.ailed.ArmedTrade;
import java.math.BigDecimal;
import java.time.Instant;

/**
 * A ready trade as the screen shows it (ADR-0039): enter when the price reaches the trigger.
 *
 * @param id ready trade id
 * @param symbol instrument
 * @param direction LONG or SHORT
 * @param setupType kind of setup
 * @param conviction 1 to 5
 * @param triggerPrice price that enters the trade
 * @param stopPrice stop-loss
 * @param target1 TP1
 * @param target2 TP2, "0" when none
 * @param target3 TP3, "0" when none
 * @param reason the AI's reason
 * @param createdAt when armed
 * @param expiresAt when the idea runs out
 * @param sourceDecisionId the AI read that made it
 */
public record ReadyTradeView(
    long id,
    String symbol,
    String direction,
    String setupType,
    int conviction,
    String triggerPrice,
    String stopPrice,
    String target1,
    String target2,
    String target3,
    String reason,
    Instant createdAt,
    Instant expiresAt,
    long sourceDecisionId) {

  /**
   * Builds the view.
   *
   * @param t the armed trade
   * @return the view
   */
  public static ReadyTradeView from(ArmedTrade t) {
    ReadyTrade r = t.idea();
    return new ReadyTradeView(
        t.id(),
        t.symbol(),
        r.direction().name(),
        r.setupType().name(),
        r.conviction(),
        price(r.trigger()),
        price(r.stop()),
        price(r.target1()),
        price(r.target2()),
        price(r.target3()),
        r.reason(),
        t.createdAt(),
        t.expiresAt(),
        t.sourceDecisionId());
  }

  /** A price as plain text. */
  private static String price(double value) {
    return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
  }
}
