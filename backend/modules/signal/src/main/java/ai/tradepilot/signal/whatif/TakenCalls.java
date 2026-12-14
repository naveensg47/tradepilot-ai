package ai.tradepilot.signal.whatif;

import java.time.Instant;
import java.util.Set;

/** Which calls the autopilot actually traded; implemented over the trade tables. */
public interface TakenCalls {

  /**
   * Returns the decisions behind trades opened since a time, including ready trades that fired.
   *
   * @param since start of the period
   * @return decision ids
   */
  Set<Long> decisionIdsSince(Instant since);
}
