package ai.tradepilot.signal.ailed;

import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.TradeSignal;
import java.math.BigDecimal;

/**
 * Port: one more look at a waiting trade that reached its price and passed every code check, before
 * it is entered (ADR-0134). Implemented by {@code signal.secondlook}.
 */
@FunctionalInterface
public interface EntrySecondLook {

  /**
   * Looks once, within a few seconds; never throws. Without an answer in time the trade is entered.
   *
   * @param trade the waiting trade
   * @param source the read that planned it
   * @param plan the entry, stop and targets that passed the code checks
   * @param price the price that reached the trigger
   * @return enter or skip
   */
  Look look(ArmedTrade trade, Decision source, TradeSignal plan, BigDecimal price);

  /**
   * The outcome of a look.
   *
   * @param skip {@code true} to leave the trade out
   * @param note one plain sentence for the decision, or {@code null} when nobody looked
   * @param priceNow the live price after the look, or {@code null} when unknown
   */
  record Look(boolean skip, String note, BigDecimal priceNow) {

    /** Enter without a look. */
    public static final Look NOT_TAKEN = new Look(false, null, null);
  }
}
