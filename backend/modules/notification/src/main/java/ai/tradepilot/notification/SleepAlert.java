package ai.tradepilot.notification;

import ai.tradepilot.common.schedule.SlowJobs;
import ai.tradepilot.execution.awake.ComputerSleep;
import ai.tradepilot.execution.awake.KeepAwakeService;
import ai.tradepilot.execution.awake.SleepMonitor;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Tells the trader, after the computer woke, that it slept while the autopilot was on (ADR-0133).
 * It cannot be sooner: a sleeping computer sends nothing.
 *
 * <p>At most one message an hour: a Mac with its lid closed can wake and sleep many times a night,
 * and the next message covers everything since the last one.
 */
@Component
public class SleepAlert {

  private static final Logger log = LoggerFactory.getLogger(SleepAlert.class);
  private static final Duration AT_MOST_EVERY = Duration.ofHours(1);
  private static final DateTimeFormatter TIME =
      DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH);
  private static final DateTimeFormatter DAY_TIME =
      DateTimeFormatter.ofPattern("d MMM, h:mm a", Locale.ENGLISH);

  private final SleepMonitor monitor;
  private final KeepAwakeService keepAwake;
  private final AlertService alerts;
  private final AlertSettings settings;
  private final Clock clock;
  private Instant lastSent;

  /**
   * @param monitor notices sleeps
   * @param keepAwake knows whether the autopilot is on
   * @param alerts sends the alert
   * @param settings the trader's time zone
   * @param clock time source
   */
  public SleepAlert(
      SleepMonitor monitor,
      KeepAwakeService keepAwake,
      AlertService alerts,
      AlertSettings settings,
      Clock clock) {
    this.monitor = monitor;
    this.keepAwake = keepAwake;
    this.alerts = alerts;
    this.settings = settings;
    this.clock = clock;
  }

  /** Scheduled entry point; never throws, and a failed message is tried again at the next run. */
  @Scheduled(
      scheduler = SlowJobs.SCHEDULER,
      initialDelayString = "${tradepilot.alerts.outage-initial-delay:60s}",
      fixedDelayString = "${tradepilot.alerts.outage-every:15s}")
  public void run() {
    try {
      check();
    } catch (RuntimeException e) {
      log.warn("Sleep alert not sent: {}", e.getMessage());
    }
  }

  /** Sends the message for a finished sleep, if there is one to tell. */
  synchronized void check() {
    Instant now = clock.instant();
    if (lastSent != null && now.isBefore(lastSent.plus(AT_MOST_EVERY))) {
      return;
    }
    Optional<ComputerSleep> sleep = monitor.toReport();
    if (sleep.isEmpty()) {
      return;
    }
    if (keepAwake.autopilotOn()) {
      try {
        alerts.deliver(new Alert(AlertType.OUTAGE, text(sleep.get())));
        lastSent = now;
      } catch (AlertDeliveryException e) {
        if (e.retryable()) {
          throw e;
        }
        log.warn("Sleep alert refused: {}", e.getMessage());
      }
    }
    monitor.reported(sleep.get());
  }

  /** The message in plain words. */
  String text(ComputerSleep sleep) {
    ZonedDateTime from = sleep.from().atZone(settings.zone());
    ZonedDateTime to = sleep.to().atZone(settings.zone());
    boolean sameDay = from.toLocalDate().equals(to.toLocalDate());
    return "💤 Your Mac slept for "
        + length(sleep.asleep())
        + " between "
        + (sameDay ? TIME : DAY_TIME).format(from)
        + " and "
        + (sameDay ? TIME : DAY_TIME).format(to)
        + ".\nThe autopilot was stopped while it slept: no new trades, and open trades had only"
        + " their stop-loss and target orders on Delta.\nTo avoid this, keep the lid open and the"
        + " charger plugged in.";
  }

  /** A length such as "45 min" or "6 h 54 min". */
  private static String length(Duration d) {
    long minutes = Math.max(1, Math.round(d.toSeconds() / 60.0));
    return minutes < 60 ? minutes + " min" : minutes / 60 + " h " + minutes % 60 + " min";
  }
}
