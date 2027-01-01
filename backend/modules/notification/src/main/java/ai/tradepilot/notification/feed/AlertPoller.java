package ai.tradepilot.notification.feed;

import ai.tradepilot.common.schedule.SlowJobs;
import ai.tradepilot.notification.Alert;
import ai.tradepilot.notification.AlertDeliveryException;
import ai.tradepilot.notification.AlertService;
import ai.tradepilot.notification.AlertSettings;
import ai.tradepilot.notification.DeliveryReceipt;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Follows every feed source every few seconds, sends an alert for each new row that deserves one,
 * and moves that source's cursor on (transactional-outbox style "change feed", ADR-0050).
 *
 * <p>Delivery rules: a row moves the cursor once its alert is sent, switched off, or not needed. A
 * delivery that may work later (network, rate limit) stops that source for this pass and is tried
 * again next pass, up to {@code tradepilot.alerts.max-attempts}; then it is given up with an error
 * log, so one bad message never blocks the ones after it. On the very first start each source
 * begins at the present: old events are never replayed.
 */
@Component
public class AlertPoller {

  private static final Logger log = LoggerFactory.getLogger(AlertPoller.class);

  /** Rows read per source per pass; a backlog drains over a few passes. */
  static final int BATCH = 20;

  private final AlertFeed feed;
  private final AlertComposer composer;
  private final TrialAlertComposer trials;
  private final AlertService alerts;
  private final AlertSettings settings;
  private final TradeChartAttacher charts;

  /**
   * Per row being retried: the parts of its alert already delivered (IR-07) and its failed tries.
   * Stored in the database since R13, so a restart mid-retry neither repeats a chart nor resets the
   * try count; cleared once the row is passed.
   */
  private final ReceiptStore receipts;

  /**
   * @param feed new rows and cursors
   * @param composer turns rows into messages
   * @param trials words the messages about trials of new strategies (ADR-0157)
   * @param alerts sends what the trader switched on
   * @param settings retry limit
   */
  public AlertPoller(
      AlertFeed feed,
      AlertComposer composer,
      TrialAlertComposer trials,
      AlertService alerts,
      AlertSettings settings) {
    this(feed, composer, trials, alerts, settings, null, new InMemoryReceiptStore());
  }

  /**
   * @param feed new rows and cursors
   * @param composer turns rows into messages
   * @param trials words the messages about trials of new strategies (ADR-0157)
   * @param alerts sends what the trader switched on
   * @param settings retry limit
   * @param charts adds a chart picture to trade opened and closed alerts (ADR-0065), or {@code
   *     null} for text only
   * @param receipts delivered parts and tries of rows being retried (R13)
   */
  @Autowired
  public AlertPoller(
      AlertFeed feed,
      AlertComposer composer,
      TrialAlertComposer trials,
      AlertService alerts,
      AlertSettings settings,
      TradeChartAttacher charts,
      ReceiptStore receipts) {
    this.feed = feed;
    this.composer = composer;
    this.trials = trials;
    this.alerts = alerts;
    this.settings = settings;
    this.charts = charts;
    this.receipts = receipts;
  }

  /** Scheduled entry point; never throws, so the schedule keeps running. */
  @Scheduled(
      scheduler = SlowJobs.SCHEDULER,
      initialDelayString = "${tradepilot.alerts.poll-initial-delay:20s}",
      fixedDelayString = "${tradepilot.alerts.poll-every:5s}")
  @SchedulerLock(name = "alert-poller", lockAtMostFor = "PT2M")
  public void run() {
    try {
      poll();
    } catch (RuntimeException e) {
      log.error("Alert pass failed", e);
    }
  }

  /** One pass over every source. */
  public synchronized void poll() {
    follow(
        FeedSource.TRADE_STEPS,
        c -> feed.tradeSteps(c, BATCH),
        s -> new Cursor(s.eventId(), null),
        this::tradeAlert);
    follow(
        FeedSource.DISCIPLINE,
        c -> feed.discipline(c, BATCH),
        s -> new Cursor(s.id(), null),
        composer::discipline);
    follow(
        FeedSource.READY_ARMED,
        c -> feed.readyArmed(c, BATCH),
        r -> new Cursor(r.id(), null),
        r -> Optional.of(composer.readyArmed(r)));
    follow(
        FeedSource.READY_FIRED,
        c -> feed.readyFired(c, BATCH),
        r -> new Cursor(r.id(), r.closedAt()),
        r -> Optional.of(composer.readyFired(r)));
    follow(
        FeedSource.REVIEWS,
        c -> feed.reviews(c, BATCH),
        r -> new Cursor(r.id(), null),
        r -> Optional.of(composer.morningReport(r)));
    follow(
        FeedSource.STRATEGY_HEALTH,
        c -> feed.strategyActions(c, BATCH),
        r -> new Cursor(r.id(), null),
        r -> Optional.of(composer.strategyHealth(r)));
    follow(
        FeedSource.TRADE_REVIEWS,
        c -> feed.tradeReviews(c, BATCH),
        r -> new Cursor(r.id(), null),
        r -> Optional.of(composer.tradeReview(r)));
    follow(
        FeedSource.TRIALS_PASSED,
        c -> feed.trialsPassed(c, BATCH),
        r -> new Cursor(r.id(), r.endedAt()),
        r -> Optional.of(trials.passed(r)));
    tellExtendedTrials();
  }

  /**
   * Tells once about each trial that goes on (ADR-0157). A trial can be found extended later than
   * one with a later end, so a single cursor would skip it; each has its own stored mark.
   */
  private void tellExtendedTrials() {
    for (TrialRow row : feed.trialsExtended(BATCH)) {
      Cursor at = new Cursor(row.id(), null);
      if (handle(FeedSource.TRIALS_EXTENDED, at, Optional.of(trials.extended(row)))) {
        feed.markTrialExtended(row.id());
      }
    }
  }

  /** A trade step's alert, with its chart when one can be drawn. */
  private Optional<Alert> tradeAlert(TradeStep step) {
    Optional<Alert> alert = composer.tradeStep(step);
    return charts == null ? alert : alert.map(a -> charts.attach(step, a));
  }

  /**
   * Handles the new rows of one source, oldest first.
   *
   * @param source the source
   * @param read reads rows after a cursor
   * @param cursorOf the cursor just past a row
   * @param compose the row's alert, empty when it is not one
   * @param <T> row type
   */
  private <T> void follow(
      FeedSource source,
      Function<Cursor, List<T>> read,
      Function<T, Cursor> cursorOf,
      Function<T, Optional<Alert>> compose) {
    Optional<Cursor> stored = feed.cursor(source);
    if (stored.isEmpty()) {
      Cursor head = feed.head(source);
      feed.saveCursor(source, head);
      log.info("Alerts for {} start now (from row {})", source, head.lastId());
      return;
    }
    for (T row : read.apply(stored.get())) {
      Cursor next = cursorOf.apply(row);
      if (!handle(source, next, compose.apply(row))) {
        break;
      }
      feed.saveCursor(source, next);
    }
  }

  /**
   * Sends one row's alert.
   *
   * @return {@code true} when the cursor may move past the row; {@code false} to try it again next
   *     pass
   */
  private boolean handle(FeedSource source, Cursor at, Optional<Alert> alert) {
    if (alert.isEmpty()) {
      return true;
    }
    long row = at.lastId();
    String key = source + ":" + row;
    ReceiptStore.Stored stored = receipts.load(source, row);
    DeliveryReceipt receipt = stored.receipt();
    try {
      alerts.deliver(alert.get(), receipt);
      receipts.clear(source, row);
      return true;
    } catch (AlertDeliveryException e) {
      int tries = stored.attempts() + 1;
      if (e.retryable() && tries < settings.maxAttempts()) {
        receipts.save(source, row, receipt, tries);
        log.warn(
            "Alert {} for {} not delivered (try {} of {}, already delivered {}): {}",
            alert.get().type(),
            key,
            tries,
            settings.maxAttempts(),
            receipt.delivered(),
            e.getMessage());
        return false;
      }
      receipts.clear(source, row);
      log.error(
          "Alert {} for {} given up after {} tries: {}",
          alert.get().type(),
          key,
          tries,
          e.getMessage());
      return true;
    }
  }
}
