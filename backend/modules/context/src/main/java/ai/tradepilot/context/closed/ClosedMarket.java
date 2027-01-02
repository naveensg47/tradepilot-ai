package ai.tradepilot.context.closed;

import java.time.Instant;

/**
 * A market that is shut now.
 *
 * @param key stable name, for example {@code NIFTY50}
 * @param name name shown to the trader
 * @param closedAt its last close
 * @param opensAt its next opening
 * @param follows how its opening follows US share futures, or {@code null} when past openings gave
 *     no reliable answer
 */
public record ClosedMarket(
    String key, String name, Instant closedAt, Instant opensAt, Follows follows) {

  /**
   * How openings followed US share futures in the past.
   *
   * @param share part of the futures' move that shows in the opening
   * @param right openings on the expected side, among those judged
   * @param judged openings in the half of the data that did not choose the share
   */
  public record Follows(double share, int right, int judged) {}
}
