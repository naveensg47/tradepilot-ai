package ai.tradepilot.journal.owntrades;

/**
 * The habits that are checked. {@link #FEES} and {@link #BIG_LOSSES} are amounts over all trades;
 * the others mark single trades and compare them with the rest.
 */
public enum HabitKey {
  /** What trading and liquidation fees took. */
  FEES,
  /** The part of losses above the size of an average win. */
  BIG_LOSSES,
  /** Delta closed the position by force. */
  LIQUIDATED,
  /** No stop-loss or target order was set. */
  NO_STOP,
  /** Opened within minutes of a losing trade. */
  QUICK_RETURN,
  /** Clearly larger than the losing trade before it. */
  BIGGER_AFTER_LOSS,
  /** Bought or sold more while the trade was behind. */
  ADDED_WHILE_LOSING,
  /** Opened after several losses on the same day. */
  AFTER_LOSSES,
  /** Opened after many other trades on the same day. */
  MANY_TRADES
}
