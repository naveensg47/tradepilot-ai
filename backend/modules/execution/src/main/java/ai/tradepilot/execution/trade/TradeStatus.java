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

  /**
   * Statuses that count toward the daily trade limit: a trade that may fill or did fill. An entry
   * that expired or was cancelled without filling is left out (ADR-0053): it took no risk, so it
   * must not use up one of the day's trades. One that part-filled first still counts.
   */
  public static final Set<TradeStatus> ENTERED =
      EnumSet.of(UNCONFIRMED, WAITING_FOR_ENTRY, OPEN, CLOSED);

  /** Statuses of an entry that ended before filling, unless it part-filled first. */
  public static final Set<TradeStatus> ENDED_BEFORE_FILL = EnumSet.of(EXPIRED, CANCELLED);

  /** Returns {@code true} while reconciliation still follows the trade. */
  public boolean isLive() {
    return LIVE.contains(this);
  }
}
