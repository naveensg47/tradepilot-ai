package ai.tradepilot.notification.feed;

import ai.tradepilot.notification.DeliveryReceipt;

/**
 * Where the alert poller keeps, per feed row being retried, which parts of its alert already went
 * out and how many tries it has had (R13). It holds no message text, chat id or token.
 */
public interface ReceiptStore {

  /**
   * A row's receipt and its failed tries so far.
   *
   * @param receipt the parts already acknowledged
   * @param attempts failed tries so far
   */
  record Stored(DeliveryReceipt receipt, int attempts) {}

  /**
   * @param source feed source
   * @param rowId source row
   * @return what is stored, or an empty receipt with no tries
   */
  Stored load(FeedSource source, long rowId);

  /**
   * Stores a row's receipt and tries after a failed delivery.
   *
   * @param source feed source
   * @param rowId source row
   * @param receipt the parts acknowledged so far
   * @param attempts failed tries so far
   */
  void save(FeedSource source, long rowId, DeliveryReceipt receipt, int attempts);

  /**
   * Forgets a row once its alert is delivered or given up.
   *
   * @param source feed source
   * @param rowId source row
   */
  void clear(FeedSource source, long rowId);
}
