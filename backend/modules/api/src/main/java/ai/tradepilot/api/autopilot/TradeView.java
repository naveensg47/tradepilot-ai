package ai.tradepilot.api.autopilot;

import ai.tradepilot.api.market.Decimals;
import ai.tradepilot.execution.trade.ManagedTrade;
import java.time.Instant;

/**
 * One real trade on the Autopilot and Positions pages. Money and prices are plain strings so no
 * precision is lost in the browser.
 *
 * @param id trade id
 * @param decisionId the decision it trades (links to AI Insights)
 * @param symbol instrument
 * @param direction LONG or SHORT
 * @param status where it stands (see {@code TradeStatus})
 * @param contracts contracts ordered
 * @param filledContracts contracts filled
 * @param plannedEntry entry limit price
 * @param stopPrice stop-loss price on the exchange
 * @param takeProfitPrice take-profit price on the exchange
 * @param entryPrice average entry fill, null until filled
 * @param exitPrice average exit fill, null until closed
 * @param fees fees paid, null until closed
 * @param pnl result after fees, null until closed
 * @param riskPct risk allowed, percent of balance
 * @param riskAmount money lost at the stop, before fees
 * @param exitReason what closed it, null until closed
 * @param note plain-language note, such as why it was rejected
 * @param createdAt when it was sent
 * @param entryExpiresAt when an unfilled entry is cancelled
 * @param openedAt when the entry fill was seen
 * @param closedAt when the close was seen
 */
public record TradeView(
    long id,
    long decisionId,
    String symbol,
    String direction,
    String status,
    long contracts,
    long filledContracts,
    String plannedEntry,
    String stopPrice,
    String takeProfitPrice,
    String entryPrice,
    String exitPrice,
    String fees,
    String pnl,
    String riskPct,
    String riskAmount,
    String exitReason,
    String note,
    Instant createdAt,
    Instant entryExpiresAt,
    Instant openedAt,
    Instant closedAt) {

  /** Converts a stored trade. */
  static TradeView from(ManagedTrade t) {
    return new TradeView(
        t.id(),
        t.decisionId(),
        t.symbol(),
        t.direction().name(),
        t.status().name(),
        t.contracts(),
        t.filledContracts(),
        Decimals.text(t.plannedEntry()),
        Decimals.text(t.stopPrice()),
        Decimals.text(t.takeProfitPrice()),
        Decimals.text(t.entryPrice()),
        Decimals.text(t.exitPrice()),
        Decimals.text(t.fees()),
        Decimals.text(t.pnl()),
        Decimals.text(t.riskPct()),
        Decimals.text(t.riskAmount()),
        t.exitReason() == null ? null : t.exitReason().name(),
        t.note(),
        t.createdAt(),
        t.entryExpiresAt(),
        t.openedAt(),
        t.closedAt());
  }
}
