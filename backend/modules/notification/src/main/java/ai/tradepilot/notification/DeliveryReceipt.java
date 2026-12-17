package ai.tradepilot.notification;

import java.util.Collection;
import java.util.EnumSet;
import java.util.Set;

/**
 * The parts of one alert the channel has already acknowledged (IR-07). An alert with a chart can go
 * out in two parts, the picture and then the full text; when the second part fails and the alert is
 * tried again, the receipt makes the retry send only what is still missing, so the trader never
 * gets the same chart twice.
 *
 * <p>A receipt lives as long as the alert is being retried. Since R13 the poller stores it with the
 * try count ({@code alert_delivery_receipt}), so a restart mid-retry still sends only what is
 * missing. Delivery stays at least once, never promised exactly once, because a channel can deliver
 * a message whose acknowledgement is lost.
 */
public final class DeliveryReceipt {

  /** A separately acknowledged part of an alert. */
  public enum Part {
    /** The chart picture with its caption. */
    PHOTO,
    /** The text message (the whole alert, or the full text after a short caption). */
    TEXT
  }

  private final EnumSet<Part> delivered = EnumSet.noneOf(Part.class);

  /** An empty receipt: nothing delivered yet. */
  public DeliveryReceipt() {}

  /**
   * A receipt restored from storage.
   *
   * @param parts the parts already acknowledged
   * @return the receipt
   */
  public static DeliveryReceipt of(Collection<Part> parts) {
    DeliveryReceipt r = new DeliveryReceipt();
    r.delivered.addAll(parts);
    return r;
  }

  /**
   * @param part a part of the alert
   * @return {@code true} when the channel already acknowledged it
   */
  public boolean has(Part part) {
    return delivered.contains(part);
  }

  /**
   * Records that the channel acknowledged a part.
   *
   * @param part the part
   */
  public void mark(Part part) {
    delivered.add(part);
  }

  /**
   * @return the acknowledged parts, for logs and tests
   */
  public Set<Part> delivered() {
    return EnumSet.copyOf(delivered);
  }
}
