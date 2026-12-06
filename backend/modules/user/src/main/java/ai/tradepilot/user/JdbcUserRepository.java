package ai.tradepilot.user;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL implementation of {@link UserRepository} on table {@code app_user}. Why that table
 * exists is documented on {@link AppUser} and in its database comment (Flyway V4).
 */
@Repository
public class JdbcUserRepository implements UserRepository {

  private static final Logger log = LoggerFactory.getLogger(JdbcUserRepository.class);

  private static final String COLUMNS = "id, email, password_hash, role, status, created_at";

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcUserRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public void insert(AppUser user) {
    jdbc.sql(
            "INSERT INTO app_user ("
                + COLUMNS
                + ") VALUES (:id, :email, :hash, :role, :status, :at)")
        .param("id", user.id())
        .param("email", user.email())
        .param("hash", user.passwordHash())
        .param("role", user.role().name())
        .param("status", user.status().name())
        .param("at", user.createdAt().atOffset(ZoneOffset.UTC))
        .update();
    log.debug("Inserted user {}", user.id());
  }

  /** {@inheritDoc} */
  @Override
  public Optional<AppUser> findByEmail(String email) {
    return jdbc.sql("SELECT " + COLUMNS + " FROM app_user WHERE email = :email")
        .param("email", email)
        .query(JdbcUserRepository::mapRow)
        .optional();
  }

  /** {@inheritDoc} */
  @Override
  public Optional<AppUser> findById(UUID id) {
    return jdbc.sql("SELECT " + COLUMNS + " FROM app_user WHERE id = :id")
        .param("id", id)
        .query(JdbcUserRepository::mapRow)
        .optional();
  }

  /** Maps one result row to an account. */
  private static AppUser mapRow(ResultSet rs, int rowNum) throws SQLException {
    return new AppUser(
        rs.getObject("id", UUID.class),
        rs.getString("email"),
        rs.getString("password_hash"),
        UserRole.valueOf(rs.getString("role")),
        UserStatus.valueOf(rs.getString("status")),
        rs.getObject("created_at", OffsetDateTime.class).toInstant());
  }
}
