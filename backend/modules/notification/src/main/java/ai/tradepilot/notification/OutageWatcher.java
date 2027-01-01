package ai.tradepilot.notification;

import ai.tradepilot.common.schedule.SlowJobs;
import ai.tradepilot.execution.autopilot.TradingAccountService;
import ai.tradepilot.execution.awake.ComputerSleep;
import ai.tradepilot.execution.awake.SleepMonitor;
import ai.tradepilot.marketdata.health.FeedHealth;
import ai.tradepilot.marketdata.health.LatencyWatchdog;
import ai.tradepilot.risk.discipline.ExchangeSyncStatus;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.EnumMap;
import java.util.Map;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Tells the trader when new trades pause because Delta cannot be reached or disagrees with the app
 * (reconciliation), or because live prices stopped or lag (latency watchdog), and again when it
 * clears.
 *
 * <p>Both problems are in-memory states, not table rows, so they are watched here rather than in
 * the feed. A problem must last {@code tradepilot.alerts.outage-min-duration} (default 60 s) before
 * it is reported, so short blips stay quiet; "back to normal" is only sent after a reported
 * problem.
 *
 * <p>Time the computer spent asleep does not count towards that minimum (ADR-0133): prices are
 * always stopped just after waking, and the sleep itself has its own message ({@link SleepAlert}).
 */
@Component
public class OutageWatcher {

  private static final Logger log = LoggerFactory.getLogger(OutageWatcher.class);

  /** The two things watched. */
  enum Source {
    /** Reconciliation: Delta unreachable or trades do not match it. */
    DELTA,
    /** Latency watchdog: live prices lag or stopped. */
    PRICES
  }

  /**
   * The state of one source.
   *
   * @param problem the problem in plain words
   * @param since when it was first seen
   * @param reported whether the trader was told
   */
  private record Open(String problem, Instant since, boolean reported) {}

  private final ExchangeSyncStatus exchangeSync;
  private final TradingAccountService accounts;
  private final LatencyWatchdog watchdog;
  private final AlertService alerts;
  private final AlertSettings settings;
  private final QuietHours quiet;
  private final SleepMonitor sleep;
  private final Clock clock;
  private final Map<Source, Open> open = new EnumMap<>(Source.class);

  /**
   * @param exchangeSync reconciliation's view of the exchange account
   * @param accounts which account trades on the exchange
   * @param watchdog live price health
   * @param alerts sends the alerts
   * @param settings minimum duration
   * @param quiet sleep mode, which needs a problem to last longer before waking the trader
   * @param sleep when this computer last slept
   * @param clock time source
   */
  public OutageWatcher(
      ExchangeSyncStatus exchangeSync,
      TradingAccountService accounts,
      LatencyWatchdog watchdog,
      AlertService alerts,
      AlertSettings settings,
      QuietHours quiet,
      SleepMonitor sleep,
      Clock clock) {
    this.exchangeSync = exchangeSync;
    this.accounts = accounts;
    this.watchdog = watchdog;
    this.alerts = alerts;
    this.settings = settings;
    this.quiet = quiet;
    this.sleep = sleep;
    this.clock = clock;
  }

  /** Scheduled entry point; never throws, so the schedule keeps running. */
  @Scheduled(
      scheduler = SlowJobs.SCHEDULER,
      initialDelayString = "${tradepilot.alerts.outage-initial-delay:60s}",
      fixedDelayString = "${tradepilot.alerts.outage-every:15s}")
  public void run() {
    try {
      check();
    } catch (RuntimeException e) {
      log.error("Outage check failed", e);
    }
  }

  /** One check of both sources. */
  public synchronized void check() {
    Instant now = clock.instant();
    observe(Source.DELTA, accounts.exchangeAccount().flatMap(exchangeSync::problem), now);
    FeedHealth health = watchdog.health();
    observe(
        Source.PRICES,
        health.healthy()
            ? Optional.empty()
            : Optional.of(health.reason() == null ? "Live prices stopped." : health.reason()),
        now);
  }

  /**
   * Moves one source's state on and sends an alert when it starts (after the minimum time) or
   * clears (after a reported start).
   */
  private void observe(Source source, Optional<String> problem, Instant now) {
    Open current = open.get(source);
    if (problem.isEmpty()) {
      if (current != null) {
        open.remove(source);
        if (current.reported()) {
          long minutes = Math.max(1, Duration.between(current.since(), now).toMinutes());
          send(
              "✅ Back to normal: the "
                  + what(source)
                  + " problem cleared after about "
                  + minutes
                  + (minutes == 1 ? " minute." : " minutes."));
        } else {
          log.debug("{} problem cleared before it was reported", source);
        }
      }
      return;
    }
    if (current == null) {
      open.put(source, new Open(problem.get(), now, false));
      log.debug("{} problem seen: {}", source, problem.get());
      return;
    }
    Duration minimum =
        quiet.asleep() ? settings.asleepOutageMinDuration() : settings.outageMinDuration();
    Instant countFrom =
        sleep
            .lastSleep()
            .map(ComputerSleep::to)
            .filter(woke -> woke.isAfter(current.since()))
            .orElse(current.since());
    boolean longEnough = !Duration.between(countFrom, now).minus(minimum).isNegative();
    if (!current.reported() && longEnough) {
      boolean sent =
          send(
              "⚠️ New trades paused: "
                  + problem.get().trim()
                  + (problem.get().contains(ExchangeSyncStatus.NO_STOP)
                      ? "\nYou will get a message when it clears."
                      : "\nOpen trades keep their stop-loss on Delta. You will get a message when it"
                          + " clears."));
      open.put(source, new Open(problem.get(), current.since(), sent));
    }
  }

  /** Plain name of a source. */
  private static String what(Source source) {
    return source == Source.DELTA ? "Delta connection" : "live price";
  }

  /**
   * Sends an outage alert.
   *
   * @return {@code true} when the trader has been told (or chose not to be); {@code false} to try
   *     again at the next check
   */
  private boolean send(String text) {
    try {
      alerts.deliver(new Alert(AlertType.OUTAGE, text));
      return true;
    } catch (AlertDeliveryException e) {
      log.warn("Outage alert not delivered: {}", e.getMessage());
      return !e.retryable();
    }
  }
}
