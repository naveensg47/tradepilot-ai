package ai.tradepilot.app;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * Shared TimescaleDB container for integration tests. {@link ServiceConnection} points the
 * application's data source at it, so tests run the real Flyway migrations.
 */
@TestConfiguration(proxyBeanMethods = false)
public class PostgresTestContainer {

  /** Same image family as docker-compose.yml so tests match local and deployed databases. */
  static final DockerImageName IMAGE =
      DockerImageName.parse("timescale/timescaledb:2.17.2-pg16")
          .asCompatibleSubstituteFor("postgres");

  /** Starts one container per test context. */
  @Bean
  @ServiceConnection
  PostgreSQLContainer postgres() {
    return new PostgreSQLContainer(IMAGE);
  }
}
