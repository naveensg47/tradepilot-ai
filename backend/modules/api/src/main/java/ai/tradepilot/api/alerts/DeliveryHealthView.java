package ai.tradepilot.api.alerts;

import ai.tradepilot.notification.AlertService;
import ai.tradepilot.notification.DeliveryHealth;
import java.time.Instant;

/**
 * JSON shape of Telegram delivery health (R18, U15, ADR-0112). Holds counts and times only.
 *
 * @param ready alerts are on and Telegram is set up, so alerts can go out at all
 * @param since when counting started (server start); earlier sends are not known
 * @param sent alerts that reached Telegram since then
 * @param failed tries that failed since then
 * @param chartFallbacks alerts whose chart Telegram refused, sent as text instead
 * @param lastSentAt when the last alert went out, or null
 * @param lastFailedAt when the last try failed, or null
 * @param lastFailure {@code UNREACHABLE} (tried again) or {@code REFUSED}, or null
 * @param lastChartFallbackAt when a chart was last replaced by text, or null
 */
public record DeliveryHealthView(
    boolean ready,
    Instant since,
    int sent,
    int failed,
    int chartFallbacks,
    Instant lastSentAt,
    Instant lastFailedAt,
    String lastFailure,
    Instant lastChartFallbackAt) {

  /**
   * Converts the service's status and counters.
   *
   * @param status whether alerts can go out
   * @param s the counters
   * @return the view
   */
  public static DeliveryHealthView from(AlertService.Status status, DeliveryHealth.Snapshot s) {
    return new DeliveryHealthView(
        status.enabled() && status.configured(),
        s.since(),
        s.sent(),
        s.failed(),
        s.chartFallbacks(),
        s.lastSentAt(),
        s.lastFailedAt(),
        s.lastFailure() == null ? null : s.lastFailure().name(),
        s.lastChartFallbackAt());
  }
}
