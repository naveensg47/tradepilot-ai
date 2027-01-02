package ai.tradepilot.notification;

import ai.tradepilot.common.schedule.SlowJobs;
import java.time.Clock;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Sends one "while you slept" message when sleep mode ends (ADR-0052), followed by the morning
 * report if one was held. Checks once a minute.
 */
@Component
public class WakeUpSummary {

  private static final Logger log = LoggerFactory.getLogger(WakeUpSummary.class);

  private final QuietHours quiet;
  private final AlertService alerts;
  private final DateTimeFormatter time;
  private final Clock clock;
  private boolean wasAsleep;

  /**
   * @param quiet what was held, and whether the trader is asleep
   * @param alerts sends the summary
   * @param settings the trader's time zone
   * @param clock time source
   */
  public WakeUpSummary(QuietHours quiet, AlertService alerts, AlertSettings settings, Clock clock) {
    this.quiet = quiet;
    this.alerts = alerts;
    this.clock = clock;
    this.time = DateTimeFormatter.ofPattern("HH:mm z", Locale.ENGLISH).withZone(settings.zone());
  }

  /** Scheduled entry point; never throws, so the schedule keeps running. */
  @Scheduled(
      scheduler = SlowJobs.SCHEDULER,
      initialDelayString = "${tradepilot.alerts.wake-check-every:60s}",
      fixedDelayString = "${tradepilot.alerts.wake-check-every:60s}")
  public void run() {
    try {
      check();
    } catch (RuntimeException e) {
      log.error("Wake-up check failed", e);
    }
  }

  /** Sends the summary on the first check after sleep mode ends. */
  public synchronized void check() {
    boolean asleep = quiet.asleep();
    if (wasAsleep && !asleep) {
      QuietHours.Held held = quiet.takeHeld();
      if (!held.isEmpty()) {
        send(text(held));
        if (held.morningReport() != null) {
          send(held.morningReport());
        }
      }
    }
    wasAsleep = asleep;
  }

  /** The summary in plain words. */
  String text(QuietHours.Held held) {
    Map<AlertType, Integer> c = held.counts();
    List<String> parts = new ArrayList<>();
    part(parts, c, AlertType.TRADE_OPENED, "trade opened", "trades opened");
    part(parts, c, AlertType.TARGET_HIT, "target reached", "targets reached");
    part(parts, c, AlertType.TRADE_CLOSED, "trade closed", "trades closed");
    part(parts, c, AlertType.READY_FIRED, "waiting trade fired", "waiting trades fired");
    part(parts, c, AlertType.READY_ARMED, "waiting trade set", "waiting trades set");
    part(
        parts,
        c,
        AlertType.READY_NEAR,
        "time the price was near a waiting trade",
        "times the price was near a waiting trade");
    part(
        parts,
        c,
        AlertType.STRATEGY_HEALTH,
        "strategy update (see the Strategies page)",
        "strategy updates (see the Strategies page)");
    String body = parts.isEmpty() ? "nothing to report." : String.join(", ", parts) + ".";
    return "☀️ Sleep mode ended at "
        + time.format(clock.instant())
        + ". While you slept: "
        + body
        + "\nDetails are on the Trades page.";
  }

  /** Adds "2 trades opened" when there were any. */
  private static void part(
      List<String> parts, Map<AlertType, Integer> c, AlertType type, String one, String many) {
    int n = c.getOrDefault(type, 0);
    if (n > 0) {
      parts.add(n + " " + (n == 1 ? one : many));
    }
  }

  /** Sends without throwing; a lost summary is not worth a retry loop. */
  private void send(String text) {
    try {
      alerts.deliverNow(text);
    } catch (AlertDeliveryException e) {
      log.warn("Wake-up summary not delivered: {}", e.getMessage());
    }
  }
}
