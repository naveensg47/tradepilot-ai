package ai.tradepilot.signal.gameplan;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Makes the game plan each morning (ADR-0080). Every 5 minutes, and once at start-up, it makes
 * today's plan when it is missing and {@link GamePlanSettings#at()} has passed, so the plan time
 * lives in one setting and a restart after it catches up. Never throws, so the schedule keeps
 * running.
 */
@Component
public class GamePlanJob {

  private static final Logger log = LoggerFactory.getLogger(GamePlanJob.class);

  private final GamePlanService service;

  /**
   * @param service makes the plan
   */
  public GamePlanJob(GamePlanService service) {
    this.service = service;
  }

  /** Every 5 minutes: makes today's plan once its time has come. */
  @Scheduled(cron = "0 */5 * * * *")
  public void morning() {
    run("morning");
  }

  /** At start-up, on its own thread so start-up is not held up: catches up a missed plan. */
  @Async
  @EventListener(ApplicationReadyEvent.class)
  public void onStart() {
    run("start-up");
  }

  /** Makes today's plan if it is missing. */
  void run(String when) {
    try {
      service.makeIfMissing();
    } catch (RuntimeException e) {
      log.error("Game plan ({}) failed", when, e);
    }
  }
}
