package ai.tradepilot.notification;

import java.time.Clock;
import java.time.Instant;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * How Telegram delivery has gone since the server started (R18, U15, ADR-0112), so Settings ›
 * Alerts can say "last alert reached your phone at 10:42" or "Telegram could not be reached at
 * 10:45, trying again" instead of leaving the trader to guess.
 *
 * <p>Kept in memory on purpose: it describes this server run only, holds no message text, chat id
 * or token, and a restart starts it again ({@code since}). Failures are stored as a plain kind, not
 * Telegram's own error text. Safe from many threads.
 */
@Component
public class DeliveryHealth {

  /** What kind of failure happened last. */
  public enum Failure {
    /** Telegram could not be reached or was busy; the alert is tried again. */
    UNREACHABLE,
    /** Telegram refused the message for good (for example a wrong chat id). */
    REFUSED
  }

  /**
   * A copy of the counters.
   *
   * @param since when counting started (server start)
   * @param sent alerts that reached Telegram
   * @param failed tries that failed
   * @param chartFallbacks alerts whose chart Telegram refused, sent as text instead
   * @param lastSentAt when the last alert went out, or null
   * @param lastFailedAt when the last try failed, or null
   * @param lastFailure what kind of failure that was, or null
   * @param lastChartFallbackAt when a chart was last replaced by text, or null
   */
  public record Snapshot(
      Instant since,
      int sent,
      int failed,
      int chartFallbacks,
      Instant lastSentAt,
      Instant lastFailedAt,
      Failure lastFailure,
      Instant lastChartFallbackAt) {}

  private final Clock clock;
  private final Instant since;
  private int sent;
  private int failed;
  private int chartFallbacks;
  private Instant lastSentAt;
  private Instant lastFailedAt;
  private Failure lastFailure;
  private Instant lastChartFallbackAt;

  /**
   * @param clock time source
   */
  @Autowired
  public DeliveryHealth(Clock clock) {
    this.clock = clock;
    this.since = clock.instant();
  }

  /** Records an alert that reached Telegram. */
  public synchronized void sent() {
    sent++;
    lastSentAt = clock.instant();
  }

  /**
   * Records a failed try.
   *
   * @param retryable whether the alert will be tried again (network or busy)
   */
  public synchronized void failed(boolean retryable) {
    failed++;
    lastFailedAt = clock.instant();
    lastFailure = retryable ? Failure.UNREACHABLE : Failure.REFUSED;
  }

  /** Records a chart that Telegram refused, so its text went alone. */
  public synchronized void chartFallback() {
    chartFallbacks++;
    lastChartFallbackAt = clock.instant();
  }

  /**
   * @return the counters as they are now
   */
  public synchronized Snapshot snapshot() {
    return new Snapshot(
        since,
        sent,
        failed,
        chartFallbacks,
        lastSentAt,
        lastFailedAt,
        lastFailure,
        lastChartFallbackAt);
  }
}
