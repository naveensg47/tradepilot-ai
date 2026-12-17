package ai.tradepilot.notification.feed;

import ai.tradepilot.notification.DeliveryReceipt;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * {@link ReceiptStore} in memory: lost on restart. Used when no database store is wired (unit
 * tests); the application uses {@link JdbcReceiptStore}.
 */
public class InMemoryReceiptStore implements ReceiptStore {

  private final Map<String, Stored> rows = new ConcurrentHashMap<>();

  /** {@inheritDoc} */
  @Override
  public Stored load(FeedSource source, long rowId) {
    Stored s = rows.get(key(source, rowId));
    return s == null
        ? new Stored(new DeliveryReceipt(), 0)
        : new Stored(DeliveryReceipt.of(s.receipt().delivered()), s.attempts());
  }

  /** {@inheritDoc} */
  @Override
  public void save(FeedSource source, long rowId, DeliveryReceipt receipt, int attempts) {
    rows.put(key(source, rowId), new Stored(DeliveryReceipt.of(receipt.delivered()), attempts));
  }

  /** {@inheritDoc} */
  @Override
  public void clear(FeedSource source, long rowId) {
    rows.remove(key(source, rowId));
  }

  /**
   * @return how many rows are being retried, for tests
   */
  public int size() {
    return rows.size();
  }

  private static String key(FeedSource source, long rowId) {
    return source + ":" + rowId;
  }
}
