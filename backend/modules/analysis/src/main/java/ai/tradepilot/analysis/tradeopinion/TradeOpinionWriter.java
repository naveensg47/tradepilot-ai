package ai.tradepilot.analysis.tradeopinion;

/**
 * Port: gives an opinion on one running trade (ADR-0175). Any failure is returned as {@link
 * TradeOpinionNotes#unavailable}, never thrown.
 */
public interface TradeOpinionWriter {

  /**
   * Asks for an opinion with one AI call, inside the daily AI budget.
   *
   * @param facts the trade, its rule and the market now, as plain text
   * @return the opinion, or why none could be written
   */
  TradeOpinionNotes write(String facts);
}
