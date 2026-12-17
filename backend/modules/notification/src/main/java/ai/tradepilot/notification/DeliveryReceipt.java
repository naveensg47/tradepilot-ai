package ai.tradepilot.notification;

import java.util.EnumSet;
import java.util.Set;

/**
 * The parts of one alert the channel has already acknowledged (IR-07). An alert with a chart can go
 * out in two parts, the picture and then the full text; when the second part fails and the alert is
 * tried again, the receipt makes the retry send only what is still missing, so the trader never
 * gets the same chart twice.
 *
 * <p>A receipt lives as long as the alert is being retried (the poller keeps one per feed row, in
 * memory). After a restart the alert may be sent again once: delivery is at least once, never
 * promised exactly once, because a channel can deliver a message whose acknowledgement is lost.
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
