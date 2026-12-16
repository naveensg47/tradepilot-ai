package ai.tradepilot.app;

import ai.tradepilot.common.exchange.ExchangeOwner;
import java.time.Clock;
import javax.sql.DataSource;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.provider.jdbctemplate.JdbcTemplateLockProvider;
import net.javacrumbs.shedlock.spring.annotation.EnableSchedulerLock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Cross-cutting infrastructure shared by all modules: clock, scheduling, asynchronous event
 * listeners and distributed locks. With virtual threads enabled, Spring Boot's task executor runs
 * each {@code @Async} call (for example one analysis per closed candle) on its own virtual thread.
 */
@Configuration(proxyBeanMethods = false)
@EnableAsync
@EnableScheduling
@EnableSchedulerLock(defaultLockAtMostFor = "PT5M")
public class PlatformConfiguration {

  /**
   * UTC clock; injected everywhere instead of calling {@code Instant.now()} so tests control time.
   */
  @Bean
  Clock clock() {
    return Clock.systemUTC();
  }

  /**
   * The account allowed to act on the shared exchange key (ADR-0068). A {@code @Bean} because the
   * value type lives in the Spring-free common module; an invalid id stops start-up.
   *
   * @param value {@code tradepilot.trading.exchange-owner-id}, blank when not set
   * @return the owner, or none
   */
  @Bean
  ExchangeOwner exchangeOwner(@Value("${tradepilot.trading.exchange-owner-id:}") String value) {
    return ExchangeOwner.parse(value);
  }

  /**
   * ShedLock provider using the {@code shedlock} table and database time, so that instances with
   * skewed clocks still agree on lock expiry.
   *
   * <p><b>Table {@code shedlock}</b> (Flyway V2). Why it exists: one row per scheduled job holds a
   * time-limited lock, so a job such as the candle poll runs on only one instance at a time.
   * ShedLock owns the table layout, so there is no entity class for it.
   */
  @Bean
  LockProvider lockProvider(DataSource dataSource) {
    return new JdbcTemplateLockProvider(
        JdbcTemplateLockProvider.Configuration.builder()
            .withJdbcTemplate(new JdbcTemplate(dataSource))
            .usingDbTime()
            .build());
  }
}
