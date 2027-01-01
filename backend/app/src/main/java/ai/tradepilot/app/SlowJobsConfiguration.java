package ai.tradepilot.app;

import ai.tradepilot.common.schedule.SlowJobs;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskScheduler;

/**
 * Gives jobs that wait for outside answers their own threads, away from the one that watches open
 * trades (ADR-0202).
 */
@Configuration(proxyBeanMethods = false)
public class SlowJobsConfiguration {

  /** Enough for both AI jobs, the news sites and the alerts to wait at the same time. */
  private static final int THREADS = 8;

  /**
   * The scheduler behind {@link SlowJobs#SCHEDULER}. Not a default candidate, so Spring Boot still
   * creates its own scheduler for every other job.
   *
   * @return the scheduler
   */
  @Bean(name = SlowJobs.SCHEDULER, defaultCandidate = false)
  ThreadPoolTaskScheduler slowJobScheduler() {
    ThreadPoolTaskScheduler scheduler = new ThreadPoolTaskScheduler();
    scheduler.setPoolSize(THREADS);
    scheduler.setThreadNamePrefix("slow-job-");
    scheduler.setDaemon(true);
    return scheduler;
  }
}
