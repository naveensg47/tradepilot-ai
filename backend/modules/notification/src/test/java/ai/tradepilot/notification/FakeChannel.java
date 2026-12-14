package ai.tradepilot.notification;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/** Test double for {@link AlertChannel}: records messages and can fail on demand. */
public class FakeChannel implements AlertChannel {

  /** Messages delivered, in order. */
  public final List<String> sent = new ArrayList<>();

  /** Failures to throw on the next sends, in order. */
  public final Deque<AlertDeliveryException> failures = new ArrayDeque<>();

  /** Whether the channel reports itself set up. */
  public boolean configured = true;

  /** {@inheritDoc} */
  @Override
  public boolean configured() {
    return configured;
  }

  /** {@inheritDoc} */
  @Override
  public void send(String text) {
    AlertDeliveryException failure = failures.poll();
    if (failure != null) {
      throw failure;
    }
    sent.add(text);
  }
}
