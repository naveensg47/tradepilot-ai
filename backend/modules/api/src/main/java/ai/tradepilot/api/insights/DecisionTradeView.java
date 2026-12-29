package ai.tradepilot.api.insights;

import ai.tradepilot.api.market.Decimals;
import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.execution.trade.ManagedTrade;
import java.time.Instant;

/**
 * The signed-in account's own order made from a decision, so AI Insights can show what the trade
 * really did next to the idea's result on paper (ADR-0020, amendment 1). Prices are the average
 * fills on the Delta account the order went to.
 *
 * @param id trade id
 * @param venue Delta account, TESTNET or LIVE
 * @param status where the trade stands, for example OPEN or CLOSED
 * @param contracts contracts ordered
 * @param filledContracts contracts the entry filled
 * @param entryPrice average entry, null until filled
 * @param exitPrice average price it closed at, null until closed
 * @param fees fees paid, null until closed
 * @param pnl result after fees in USD, null until closed
 * @param exitReason what closed it, null until closed
 * @param note plain-language note, such as why it was not placed
 * @param closedAt when it closed
 */
public record DecisionTradeView(
    long id,
    String venue,
    String status,
    long contracts,
    long filledContracts,
    String entryPrice,
    String exitPrice,
    String fees,
    String pnl,
    String exitReason,
    String note,
    Instant closedAt) {

  /**
   * Converts a trade.
   *
   * @param t the trade
   * @param venue the Delta account it was sent to
   * @return the view
   */
  static DecisionTradeView from(ManagedTrade t, ExchangeVenue venue) {
    return new DecisionTradeView(
        t.id(),
        venue.name(),
        t.status().name(),
        t.contracts(),
        t.filledContracts(),
        Decimals.text(t.entryPrice()),
        Decimals.text(t.exitPrice()),
        Decimals.text(t.fees()),
        Decimals.text(t.pnl()),
        t.exitReason() == null ? null : t.exitReason().name(),
        t.note(),
        t.closedAt());
  }
}
