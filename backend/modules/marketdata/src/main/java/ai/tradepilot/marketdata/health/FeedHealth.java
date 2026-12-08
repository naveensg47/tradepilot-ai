package ai.tradepilot.marketdata.health;

import java.time.Instant;
import java.util.Map;

/**
 * Snapshot of the latency watchdog, shown on the Autopilot page and read by the discipline layer.
 *
 * @param state healthy or paused
 * @param reason why it is paused, in plain words; {@code null} when healthy
 * @param since when the current state began
 * @param p95LagMs 95th percentile of feed lag over the window in milliseconds; {@code null} when no
 *     prices arrived in the window
 * @param lastTickAgeMs per symbol, milliseconds since its last price arrived; absent when none yet
 * @param resumesAt when entries resume if it stays healthy; {@code null} unless recovering
 */
public record FeedHealth(
    FeedHealthState state,
    String reason,
    Instant since,
    Long p95LagMs,
    Map<String, Long> lastTickAgeMs,
    Instant resumesAt) {

  /** Copies the map. */
  public FeedHealth {
    lastTickAgeMs = Map.copyOf(lastTickAgeMs);
  }

  /** Returns {@code true} when entries are allowed as far as the feed is concerned. */
  public boolean healthy() {
    return state == FeedHealthState.HEALTHY;
  }
}
