package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.common.schedule.SlowJobs;
import java.lang.reflect.Method;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.task.TaskExecutionAutoConfiguration;
import org.springframework.boot.autoconfigure.task.TaskSchedulingAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.type.classreading.CachingMetadataReaderFactory;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.annotation.Scheduled;

/** Jobs that wait for outside answers must not hold up the watch over open trades (ADR-0202). */
class SlowJobsTest {

  /**
   * Jobs that may share the thread that watches open trades: quick, or about orders and prices. Add
   * a job here only when it never waits for the AI, a news site or Telegram.
   */
  private static final Set<String> SHARE_THE_TRADE_THREAD =
      Set.of(
          "AiTestService.wake",
          "CandleCloseWatcher.poll",
          "CycleMonitor.monitor",
          "DisciplineEngine.evaluateAll",
          "ForwardCollector.tick",
          "KeepAwakeService.check",
          "LatencyWatchdog.evaluate",
          "NewsAlertService.check",
          "NewsMoveTrader.prepare",
          "PastDayAi.wake",
          "ResultChecker.run",
          "SleepMonitor.beat",
          "TradeManager.run",
          "TradeReconciler.run");

  @Test
  void everyOtherRepeatedJobHasItsOwnThreads() throws Exception {
    Set<String> sharing = new TreeSet<>();
    var metadata = new CachingMetadataReaderFactory();
    for (var file :
        new PathMatchingResourcePatternResolver()
            .getResources("classpath*:ai/tradepilot/**/*.class")) {
      var type = metadata.getMetadataReader(file).getAnnotationMetadata();
      if (!type.hasAnnotatedMethods(Scheduled.class.getName())
          || type.getClassName().startsWith(SlowJobsTest.class.getName())) {
        continue;
      }
      Class<?> job = Class.forName(type.getClassName());
      for (Method method : job.getDeclaredMethods()) {
        Scheduled when = method.getAnnotation(Scheduled.class);
        // Spring starts jobs with a cron time or a fixed rate on a new virtual thread each time.
        if (when != null
            && (when.fixedDelay() >= 0 || !when.fixedDelayString().isEmpty())
            && !when.scheduler().equals(SlowJobs.SCHEDULER)) {
          sharing.add(job.getSimpleName() + "." + method.getName());
        }
      }
    }
    assertThat(sharing).containsExactlyInAnyOrderElementsOf(SHARE_THE_TRADE_THREAD);
  }

  @Test
  void aJobThatWaitsDoesNotStopTheOthers() {
    new ApplicationContextRunner()
        .withPropertyValues("spring.threads.virtual.enabled=true")
        .withConfiguration(
            AutoConfigurations.of(
                TaskExecutionAutoConfiguration.class, TaskSchedulingAutoConfiguration.class))
        .withUserConfiguration(SlowJobsConfiguration.class, Jobs.class)
        .run(context -> {
          assertThat(context).hasNotFailed().hasBean("taskScheduler");
          Waiting waiting = context.getBean(Waiting.class);
          Quick quick = context.getBean(Quick.class);
          try {
            assertThat(waiting.started.await(10, TimeUnit.SECONDS)).isTrue();
            assertThat(quick.runs.await(10, TimeUnit.SECONDS)).isTrue();
          } finally {
            waiting.answer.countDown();
          }
        });
  }

  /** One job of each kind. */
  @Configuration(proxyBeanMethods = false)
  @EnableAsync
  @EnableScheduling
  static class Jobs {
    /** A job whose answer does not come. */
    @Bean
    Waiting waiting() {
      return new Waiting();
    }

    /** A job that must go on meanwhile. */
    @Bean
    Quick quick() {
      return new Quick();
    }
  }

  /** Stands for a slow AI answer. */
  static class Waiting {
    final CountDownLatch started = new CountDownLatch(1);
    final CountDownLatch answer = new CountDownLatch(1);

    /** Waits until the test ends. */
    @Scheduled(scheduler = SlowJobs.SCHEDULER, fixedDelay = 10)
    void run() throws InterruptedException {
      started.countDown();
      answer.await();
    }
  }

  /** Stands for the trade manager; counts only passes made while the other job waits. */
  static class Quick {
    final CountDownLatch runs = new CountDownLatch(5);

    /** One pass. */
    @Scheduled(initialDelay = 300, fixedDelay = 10)
    void run() {
      runs.countDown();
    }
  }
}
