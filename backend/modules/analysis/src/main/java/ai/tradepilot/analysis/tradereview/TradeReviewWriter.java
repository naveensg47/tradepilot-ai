package ai.tradepilot.analysis.tradereview;

/**
 * Port: reviews one closed trade (ADR-0135). Any failure is returned as {@link
 * TradeReviewNotes#unavailable}, never thrown.
 */
public interface TradeReviewWriter {

  /**
   * Reviews a trade with one AI call, inside the daily AI budget.
   *
   * @param facts the plan, what the price did and how the trade ended, as plain text
   * @return the notes, or why none could be written
   */
  TradeReviewNotes write(String facts);
}
