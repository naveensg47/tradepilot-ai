package ai.tradepilot.signal.mylevels;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL implementation of {@link UserLevelRepository} on table {@code user_level}. Why the
 * table exists is documented on {@link UserLevel}.
 */
@Repository
public class JdbcUserLevelRepository implements UserLevelRepository {

  private static final String COLUMNS =
      "id, user_id, symbol, price, note, created_at, updated_at, last_reached_at";

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcUserLevelRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public List<UserLevel> findAll(UUID userId) {
    return jdbc.sql(
            "SELECT " + COLUMNS + " FROM user_level WHERE user_id = :user ORDER BY symbol, price")
        .param("user", userId)
        .query(JdbcUserLevelRepository::map)
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public Optional<UserLevel> find(UUID userId, long id) {
    return jdbc.sql("SELECT " + COLUMNS + " FROM user_level WHERE user_id = :user AND id = :id")
        .param("user", userId)
        .param("id", id)
        .query(JdbcUserLevelRepository::map)
        .optional();
  }

  /** {@inheritDoc} */
  @Override
  public int count(UUID userId, String symbol) {
    Integer n =
        jdbc.sql("SELECT count(*) FROM user_level WHERE user_id = :user AND symbol = :symbol")
            .param("user", userId)
            .param("symbol", symbol)
            .query(Integer.class)
            .single();
    return n == null ? 0 : n;
  }

  /** {@inheritDoc} */
  @Override
  public UserLevel insert(UUID userId, String symbol, BigDecimal price, String note, Instant at) {
    return jdbc.sql(
            "INSERT INTO user_level (user_id, symbol, price, note, created_at, updated_at)"
                + " VALUES (:user, :symbol, :price, :note, :at, :at) RETURNING "
                + COLUMNS)
        .param("user", userId)
        .param("symbol", symbol)
        .param("price", price)
        .param("note", note)
        .param("at", utc(at))
        .query(JdbcUserLevelRepository::map)
        .single();
  }

  /** {@inheritDoc} */
  @Override
  public Optional<UserLevel> update(
      UUID userId, long id, BigDecimal price, String note, Instant at) {
    return jdbc.sql(
            "UPDATE user_level SET price = :price, note = :note, updated_at = :at,"
                + " last_reached_at = CASE WHEN price = :price THEN last_reached_at END"
                + " WHERE user_id = :user AND id = :id RETURNING "
                + COLUMNS)
        .param("user", userId)
        .param("id", id)
        .param("price", price)
        .param("note", note)
        .param("at", utc(at))
        .query(JdbcUserLevelRepository::map)
        .optional();
  }

  /** {@inheritDoc} */
  @Override
  public boolean delete(UUID userId, long id) {
    return jdbc.sql("DELETE FROM user_level WHERE user_id = :user AND id = :id")
            .param("user", userId)
            .param("id", id)
            .update()
        > 0;
  }

  /** {@inheritDoc} */
  @Override
  public void markReached(long id, Instant at) {
    jdbc.sql("UPDATE user_level SET last_reached_at = :at WHERE id = :id")
        .param("id", id)
        .param("at", utc(at))
        .update();
  }

  /** Maps one row. */
  private static UserLevel map(ResultSet rs, int row) throws SQLException {
    return new UserLevel(
        rs.getLong("id"),
        rs.getObject("user_id", UUID.class),
        rs.getString("symbol"),
        rs.getBigDecimal("price"),
        rs.getString("note"),
        instant(rs, "created_at"),
        instant(rs, "updated_at"),
        instant(rs, "last_reached_at"));
  }

  /** Reads a nullable TIMESTAMPTZ column. */
  private static Instant instant(ResultSet rs, String column) throws SQLException {
    OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
    return value == null ? null : value.toInstant();
  }

  /** Converts an instant for TIMESTAMPTZ columns. */
  private static OffsetDateTime utc(Instant at) {
    return at.atOffset(ZoneOffset.UTC);
  }
}
