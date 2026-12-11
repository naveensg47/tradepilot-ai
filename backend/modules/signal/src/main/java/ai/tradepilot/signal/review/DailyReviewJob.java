package ai.tradepilot.signal.review;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Runs the nightly review each morning (ADR-0043), by default at 06:30 in the trader's time zone,
 * and once at start-up when yesterday's review is missing (the app was off at 06:30). Never throws,
 * so the schedule keeps running.
 */
@Component
public class DailyReviewJob {

  private static final Logger log = LoggerFactory.getLogger(DailyReviewJob.class);

  private final DailyReviewService service;
  private final ReviewSettings settings;

  /**
   * @param service writes the review
   * @param settings on/off
   */
  public DailyReviewJob(DailyReviewService service, ReviewSettings settings) {
    this.service = service;
    this.settings = settings;
  }

  /** Each morning: yesterday's review. */
  @Scheduled(
      cron = "${tradepilot.review.cron:0 30 6 * * *}",
      zone = "${tradepilot.review.zone:Asia/Kolkata}")
  public void morning() {
    run("morning");
  }

  /** At start-up, on its own thread so start-up is not held up: catches up a missed review. */
  @Async
  @EventListener(ApplicationReadyEvent.class)
  public void onStart() {
    run("start-up");
  }

  /** Writes yesterday's review if it is missing. */
  void run(String when) {
    if (!settings.enabled()) {
      return;
    }
    try {
      service.reviewYesterdayIfMissing();
    } catch (RuntimeException e) {
      log.error("Nightly review ({}) failed", when, e);
    }
  }
}
