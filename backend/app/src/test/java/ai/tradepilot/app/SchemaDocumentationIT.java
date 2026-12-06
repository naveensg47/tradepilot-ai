package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Guards the schema convention from ADR-0010: after all Flyway migrations have run, every table in
 * the {@code public} schema must carry a database comment that says why it exists.
 *
 * <p>A new migration that creates a table without {@code COMMENT ON TABLE} fails this test in CI,
 * so the "why" can never be forgotten.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(PostgresTestContainer.class)
class SchemaDocumentationIT {

  /** Selects ordinary and partitioned tables in {@code public} that have no table comment. */
  private static final String UNDOCUMENTED_TABLES_SQL =
      """
      SELECT c.relname FROM pg_class c
      JOIN pg_namespace n ON n.oid = c.relnamespace
      WHERE n.nspname = 'public' AND c.relkind IN ('r', 'p')
        AND c.relname <> 'flyway_schema_history'
        AND coalesce(obj_description(c.oid, 'pg_class'), '') NOT LIKE 'Why:%'
      ORDER BY c.relname
      """;

  @Autowired private JdbcTemplate jdbcTemplate;

  @Test
  void everyTableExplainsWhyItExists() {
    List<String> undocumented = jdbcTemplate.queryForList(UNDOCUMENTED_TABLES_SQL, String.class);

    assertThat(undocumented)
        .as("Tables without a COMMENT ON TABLE ... IS 'Why: ...' (see ADR-0010)")
        .isEmpty();
  }
}
