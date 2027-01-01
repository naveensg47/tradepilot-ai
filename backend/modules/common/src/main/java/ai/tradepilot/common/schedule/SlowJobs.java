package ai.tradepilot.common.schedule;

/**
 * The scheduler for repeated jobs that may take long (ADR-0201).
 *
 * <p>All jobs with a fixed delay share one thread unless they name another scheduler. That thread
 * watches stops and targets, compares the trades with Delta and checks that prices still arrive, so
 * a job there must never wait for the AI, a news site or Telegram.
 */
public final class SlowJobs {

  /** Bean name, for {@code @Scheduled(scheduler = SlowJobs.SCHEDULER)}. */
  public static final String SCHEDULER = "slowJobScheduler";

  private SlowJobs() {}
}
