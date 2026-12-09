package ai.tradepilot.execution.trade;

import java.util.EnumSet;
import java.util.Set;

/** Where a real trade stands. Reconciliation moves it along as the exchange reports. */
public enum TradeStatus {
  /** Saved, the bracket order is being sent. */
  PLACING,
  /** Sent, but the answer was lost (timeout). Reconciliation looks it up by client order id. */
  UNCONFIRMED,
  /** Not placed: the exchange refused it, or a last check before sending stopped it. */
  REJECTED,
  /** The entry limit order rests on the book; its stop-loss and take-profit wait with it. */
  WAITING_FOR_ENTRY,
  /** The entry filled: a position is open, protected by its stop-loss on the exchange. */
  OPEN,
  /** The position is closed; exit price, fees and profit are known. */
  CLOSED,
  /** The entry did not fill in time and was cancelled. */
  EXPIRED,
  /** The entry was cancelled before it filled (kill switch or by hand on the exchange). */
  CANCELLED;

  /** Statuses reconciliation still follows. */
  public static final Set<TradeStatus> LIVE =
      EnumSet.of(PLACING, UNCONFIRMED, WAITING_FOR_ENTRY, OPEN);

  /** Statuses that count as a trade entered (sent to the exchange). */
  public static final Set<TradeStatus> ENTERED =
      EnumSet.of(UNCONFIRMED, WAITING_FOR_ENTRY, OPEN, CLOSED, EXPIRED, CANCELLED);

  /** Returns {@code true} while reconciliation still follows the trade. */
  public boolean isLive() {
    return LIVE.contains(this);
  }
}
