package ai.tradepilot.risk.discipline;

import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

/**
 * PostgreSQL implementation of {@link DisciplineRepository} on tables {@code discipline_profile},
 * {@code pending_setting_change} and {@code discipline_event} (Flyway V9). Why each table exists is
 * documented on {@link DisciplineProfile}, {@link PendingSettingChange} and {@link
 * DisciplineEvent}.
 *
 * <p>Each {@link DisciplineSetting} maps to the column of the same name in snake case, so adding a
 * limit means one enum constant and one migration column.
 */
@Repository
public class JdbcDisciplineRepository implements DisciplineRepository {

  private static final Logger log = LoggerFactory.getLogger(JdbcDisciplineRepository.class);

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcDisciplineRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public int ensureProfiles(DisciplineSettings defaults, Instant now) {
    return jdbc.sql(
            insertProfileSql(
                "SELECT u.id, ",
                " FROM app_user u WHERE u.status = 'ACTIVE'"
                    + " AND NOT EXISTS (SELECT 1 FROM discipline_profile p WHERE p.user_id = u.id)"))
        .params(settingParams(defaults))
        .param("now", utc(now))
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public DisciplineProfile loadOrCreate(UUID userId, DisciplineSettings defaults, Instant now) {
    Optional<DisciplineProfile> found = find(userId);
    if (found.isPresent()) {
      return found.get();
    }
    jdbc.sql(insertProfileSql("VALUES (:user, ", ") ON CONFLICT (user_id) DO NOTHING"))
        .params(settingParams(defaults))
        .param("user", userId)
        .param("now", utc(now))
        .update();
    log.info("Created discipline profile with default limits for user {}", userId);
    return find(userId).orElseThrow();
  }

  /** {@inheritDoc} */
  @Override
  public Optional<DisciplineProfile> find(UUID userId) {
    return jdbc.sql("SELECT * FROM discipline_profile WHERE user_id = :user")
        .param("user", userId)
        .query(JdbcDisciplineRepository::mapProfile)
        .optional();
  }

  /** {@inheritDoc} */
  @Override
  public List<DisciplineProfile> findAll() {
    return jdbc.sql("SELECT * FROM discipline_profile ORDER BY created_at")
        .query(JdbcDisciplineRepository::mapProfile)
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public void updateSetting(UUID userId, DisciplineSetting setting, BigDecimal value, Instant now) {
    jdbc.sql(
            "UPDATE discipline_profile SET "
                + column(setting)
                + " = :value, updated_at = :now WHERE user_id = :user")
        .param("value", value)
        .param("now", utc(now))
        .param("user", userId)
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public void markKilled(UUID userId, Instant now) {
    jdbc.sql(
            "UPDATE discipline_profile SET killed_at = :now, resume_at = NULL, updated_at = :now"
                + " WHERE user_id = :user")
        .param("now", utc(now))
        .param("user", userId)
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public void setResumeAt(UUID userId, Instant resumeAt, Instant now) {
    jdbc.sql(
            "UPDATE discipline_profile SET resume_at = :resume, updated_at = :now"
                + " WHERE user_id = :user AND killed_at IS NOT NULL")
        .param("resume", utc(resumeAt))
        .param("now", utc(now))
        .param("user", userId)
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public void clearKill(UUID userId, Instant now) {
    jdbc.sql(
            "UPDATE discipline_profile SET killed_at = NULL, resume_at = NULL, updated_at = :now"
                + " WHERE user_id = :user")
        .param("now", utc(now))
        .param("user", userId)
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public boolean compareAndSetState(
      UUID userId, DisciplineState expected, DisciplineState next, Instant now) {
    return jdbc.sql(
                "UPDATE discipline_profile SET last_state = :next, updated_at = :now"
                    + " WHERE user_id = :user AND last_state = :expected")
            .param("next", next.name())
            .param("now", utc(now))
            .param("user", userId)
            .param("expected", expected.name())
            .update()
        == 1;
  }

  /** {@inheritDoc} */
  @Override
  public List<PendingSettingChange> findPending(UUID userId) {
    return jdbc.sql(
            "SELECT * FROM pending_setting_change WHERE user_id = :user AND status = 'PENDING'"
                + " ORDER BY requested_at")
        .param("user", userId)
        .query((rs, n) ->
            new PendingSettingChange(
                rs.getLong("id"),
                rs.getObject("user_id", UUID.class),
                DisciplineSetting.valueOf(rs.getString("setting")),
                rs.getBigDecimal("old_value"),
                rs.getBigDecimal("new_value"),
                instant(rs, "requested_at"),
                instant(rs, "applies_at")))
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public void insertPending(PendingSettingChange c) {
    jdbc.sql(
            "INSERT INTO pending_setting_change (user_id, setting, old_value, new_value,"
                + " requested_at, applies_at) VALUES (:user, :setting, :old, :new, :at, :applies)")
        .param("user", c.userId())
        .param("setting", c.setting().name())
        .param("old", c.oldValue())
        .param("new", c.newValue())
        .param("at", utc(c.requestedAt()))
        .param("applies", utc(c.appliesAt()))
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public void resolvePending(long id, boolean applied, Instant now) {
    jdbc.sql(
            "UPDATE pending_setting_change SET status = :status, resolved_at = :now"
                + " WHERE id = :id AND status = 'PENDING'")
        .param("status", applied ? "APPLIED" : "CANCELLED")
        .param("now", utc(now))
        .param("id", id)
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public void append(DisciplineEvent e) {
    jdbc.sql(
            "INSERT INTO discipline_event (user_id, event_type, reason, detail, occurred_at)"
                + " VALUES (:user, :type, :reason, :detail, :at)")
        .param("user", e.userId())
        .param("type", e.type().name())
        .param("reason", e.reason())
        .param("detail", e.detail())
        .param("at", utc(e.occurredAt()))
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public boolean enteredStateSince(
      UUID userId, DisciplineState state, Instant since, String exceptWhy) {
    Integer count =
        jdbc.sql(
                "SELECT count(*) FROM discipline_event WHERE user_id = :user"
                    + " AND event_type = 'STATE_CHANGED' AND reason = :state"
                    + " AND occurred_at >= :since"
                    + " AND right(COALESCE(detail, ''), length(:except)) <> :except")
            .param("user", userId)
            .param("except", exceptWhy)
            .param("state", state.name())
            .param("since", utc(since))
            .query(Integer.class)
            .single();
    return count != null && count > 0;
  }

  /**
   * {@inheritDoc}
   *
   * <p>A transaction-scoped advisory lock on (account, event type) serialises writers, including
   * other app instances, without a new unique index; the lock ends with the transaction.
   */
  @Override
  @Transactional
  public boolean appendOnceSince(DisciplineEvent event, Instant since) {
    jdbc.sql("SELECT pg_advisory_xact_lock(hashtext(:key))")
        .param("key", "discipline_event:" + event.userId() + ":" + event.type().name())
        .query((rs, n) -> 1)
        .list();
    if (hasEventSince(event.userId(), event.type(), since)) {
      return false;
    }
    append(event);
    return true;
  }

  /** {@inheritDoc} */
  @Override
  @Transactional
  public boolean appendSwitch(
      DisciplineEvent event, DisciplineEventType on, DisciplineEventType off) {
    jdbc.sql("SELECT pg_advisory_xact_lock(hashtext(:key))")
        .param("key", "discipline_event:" + event.userId() + ":" + on.name())
        .query((rs, n) -> 1)
        .list();
    String newest =
        jdbc.sql(
                "SELECT event_type FROM discipline_event WHERE user_id = :user"
                    + " AND event_type IN (:on, :off) ORDER BY occurred_at DESC, id DESC LIMIT 1")
            .param("user", event.userId())
            .param("on", on.name())
            .param("off", off.name())
            .query(String.class)
            .optional()
            .orElse(null);
    boolean isOn = on.name().equals(newest);
    if (event.type() == on ? isOn : !isOn) {
      return false;
    }
    append(event);
    return true;
  }

  /** {@inheritDoc} */
  @Override
  public boolean hasEventSince(UUID userId, DisciplineEventType type, Instant since) {
    Integer count =
        jdbc.sql(
                "SELECT count(*) FROM discipline_event WHERE user_id = :user"
                    + " AND event_type = :type AND occurred_at >= :since")
            .param("user", userId)
            .param("type", type.name())
            .param("since", utc(since))
            .query(Integer.class)
            .single();
    return count != null && count > 0;
  }

  /** {@inheritDoc} */
  @Override
  public List<DisciplineEvent> recentEvents(UUID userId, int limit) {
    return jdbc.sql(
            "SELECT * FROM discipline_event WHERE user_id = :user OR user_id IS NULL"
                + " ORDER BY occurred_at DESC, id DESC LIMIT :limit")
        .param("user", userId)
        .param("limit", limit)
        .query((rs, n) ->
            new DisciplineEvent(
                rs.getLong("id"),
                rs.getObject("user_id", UUID.class),
                DisciplineEventType.valueOf(rs.getString("event_type")),
                rs.getString("reason"),
                rs.getString("detail"),
                instant(rs, "occurred_at")))
        .list();
  }

  /** Builds the profile INSERT around a prefix (user id source) and a suffix. */
  private static String insertProfileSql(String prefix, String suffix) {
    StringBuilder columns = new StringBuilder("user_id");
    StringBuilder values = new StringBuilder(prefix);
    for (DisciplineSetting s : DisciplineSetting.values()) {
      columns.append(", ").append(column(s));
      values.append(':').append(s.name()).append(", ");
    }
    columns.append(", last_state, created_at, updated_at");
    values.append("'ACTIVE', :now, :now");
    return "INSERT INTO discipline_profile (" + columns + ") " + values + suffix;
  }

  /** Binds every setting under its enum name. */
  private static Map<String, Object> settingParams(DisciplineSettings settings) {
    Map<String, Object> params = new HashMap<>();
    settings.values().forEach((k, v) -> params.put(k.name(), v));
    return params;
  }

  /** Maps one profile row. */
  private static DisciplineProfile mapProfile(ResultSet rs, int rowNum) throws SQLException {
    EnumMap<DisciplineSetting, BigDecimal> values = new EnumMap<>(DisciplineSetting.class);
    for (DisciplineSetting s : DisciplineSetting.values()) {
      values.put(s, rs.getBigDecimal(column(s)));
    }
    return new DisciplineProfile(
        rs.getObject("user_id", UUID.class),
        new DisciplineSettings(values),
        instant(rs, "killed_at"),
        instant(rs, "resume_at"),
        DisciplineState.valueOf(rs.getString("last_state")),
        instant(rs, "updated_at"));
  }

  /** Column of a setting: its enum name in lower case (snake case already). */
  static String column(DisciplineSetting setting) {
    return setting.name().toLowerCase(Locale.ROOT);
  }

  /** Reads a nullable TIMESTAMPTZ column. */
  private static Instant instant(ResultSet rs, String column) throws SQLException {
    OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
    return value == null ? null : value.toInstant();
  }

  /** Converts an instant for TIMESTAMPTZ columns. */
  private static OffsetDateTime utc(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }
}
