package ai.tradepilot.app;

import java.time.Clock;
import javax.sql.DataSource;
import net.javacrumbs.shedlock.core.LockProvider;
import net.javacrumbs.shedlock.provider.jdbctemplate.JdbcTemplateLockProvider;
import net.javacrumbs.shedlock.spring.annotation.EnableSchedulerLock;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Cross-cutting infrastructure shared by all modules: clock, scheduling and distributed locks. */
@Configuration(proxyBeanMethods = false)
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
   * ShedLock provider using the {@code shedlock} table and database time, so that instances with
   * skewed clocks still agree on lock expiry.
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
