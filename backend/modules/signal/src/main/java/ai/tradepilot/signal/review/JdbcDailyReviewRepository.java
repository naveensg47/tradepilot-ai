package ai.tradepilot.signal.review;

import ai.tradepilot.common.exchange.ExchangeOwner;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL implementation of {@link DailyReviewRepository} on table {@code daily_review}. Why the
 * table exists is documented on {@link DailyReview}. Lessons are stored one per line.
 *
 * <p>{@link #find} and {@link #latest} return only reviews the current exchange owner may use
 * ({@link DailyReview#visibleTo}, IR-02), so the AI's reads, the morning report, {@code /debrief}
 * and the next night's review all follow the same provenance rule.
 */
@Repository
public class JdbcDailyReviewRepository implements DailyReviewRepository {

  /** Rows the current owner may use (IR-02); {@code :owner} is the owner's id, or null. */
  private static final String VISIBLE = "(NOT owner_inputs OR inputs_from = CAST(:owner AS uuid))";

  private final JdbcClient jdbc;
  private final ExchangeOwner owner;

  /**
   * @param jdbc client bound to the application data source
   * @param owner the exchange owner; reviews taught by someone else's inputs stay hidden (IR-02)
   */
  public JdbcDailyReviewRepository(JdbcClient jdbc, ExchangeOwner owner) {
    this.jdbc = jdbc;
    this.owner = owner;
  }

  /** {@inheritDoc} */
  @Override
  public DailyReview save(DailyReview r) {
    long id =
        jdbc.sql(
                """
                INSERT INTO daily_review (review_date, zone, window_start, window_end, calls, wins,
                    losses, net_points, summary, lessons, lessons_by_ai, report, facts, ai_model,
                    ai_input_tokens, ai_output_tokens, created_at, owner_inputs, inputs_from)
                VALUES (:day, :zone, :start, :end, :calls, :wins, :losses, :net, :summary,
                    :lessons, :byAi, :report, :facts, :model, :input, :output, :created,
                    :ownerInputs, :inputsFrom)
                ON CONFLICT (review_date) DO UPDATE SET zone = EXCLUDED.zone,
                    window_start = EXCLUDED.window_start, window_end = EXCLUDED.window_end,
                    calls = EXCLUDED.calls, wins = EXCLUDED.wins, losses = EXCLUDED.losses,
                    net_points = EXCLUDED.net_points, summary = EXCLUDED.summary,
                    lessons = EXCLUDED.lessons, lessons_by_ai = EXCLUDED.lessons_by_ai,
                    report = EXCLUDED.report, facts = EXCLUDED.facts,
                    ai_model = EXCLUDED.ai_model,
                    ai_input_tokens = daily_review.ai_input_tokens + EXCLUDED.ai_input_tokens,
                    ai_output_tokens = daily_review.ai_output_tokens + EXCLUDED.ai_output_tokens,
                    created_at = EXCLUDED.created_at,
                    owner_inputs = EXCLUDED.owner_inputs, inputs_from = EXCLUDED.inputs_from
                RETURNING id
                """)
            .param("day", r.reviewDate())
            .param("zone", r.zone())
            .param("start", utc(r.windowStart()))
            .param("end", utc(r.windowEnd()))
            .param("calls", r.calls())
            .param("wins", r.wins())
            .param("losses", r.losses())
            .param("net", r.netPoints())
            .param("summary", r.summary())
            .param("lessons", String.join("\n", r.lessons()))
            .param("byAi", r.lessonsByAi())
            .param("report", r.report())
            .param("facts", r.facts())
            .param("model", r.aiModel())
            .param("input", r.aiInputTokens())
            .param("output", r.aiOutputTokens())
            .param("created", utc(r.createdAt()))
            .param("ownerInputs", r.ownerInputs())
            .param("inputsFrom", r.inputsFrom(), java.sql.Types.OTHER)
            .query(Long.class)
            .single();
    return jdbc.sql("SELECT * FROM daily_review WHERE id = :id")
        .param("id", id)
        .query(JdbcDailyReviewRepository::map)
        .single();
  }

  /** {@inheritDoc} */
  @Override
  public Optional<DailyReview> find(LocalDate day) {
    return jdbc.sql("SELECT * FROM daily_review WHERE review_date = :day AND " + VISIBLE)
        .param("day", day)
        .param("owner", owner.id().orElse(null), java.sql.Types.OTHER)
        .query(JdbcDailyReviewRepository::map)
        .optional();
  }

  /** {@inheritDoc} */
  @Override
  public Optional<DailyReview> latest() {
    return jdbc.sql(
            "SELECT * FROM daily_review WHERE " + VISIBLE + " ORDER BY review_date DESC LIMIT 1")
        .param("owner", owner.id().orElse(null), java.sql.Types.OTHER)
        .query(JdbcDailyReviewRepository::map)
        .optional();
  }

  /** Maps one row. */
  private static DailyReview map(ResultSet rs, int rowNum) throws SQLException {
    String lessons = rs.getString("lessons");
    List<String> list =
        lessons == null || lessons.isBlank()
            ? List.of()
            : Arrays.stream(lessons.split("\n")).filter(l -> !l.isBlank()).toList();
    return new DailyReview(
        rs.getLong("id"),
        rs.getObject("review_date", LocalDate.class),
        rs.getString("zone"),
        instant(rs, "window_start"),
        instant(rs, "window_end"),
        rs.getInt("calls"),
        rs.getInt("wins"),
        rs.getInt("losses"),
        rs.getBigDecimal("net_points"),
        rs.getString("summary"),
        list,
        rs.getBoolean("lessons_by_ai"),
        rs.getString("report"),
        rs.getString("facts"),
        rs.getString("ai_model"),
        rs.getLong("ai_input_tokens"),
        rs.getLong("ai_output_tokens"),
        instant(rs, "created_at"),
        rs.getBoolean("owner_inputs"),
        rs.getObject("inputs_from", UUID.class));
  }

  /** Reads a nullable TIMESTAMPTZ column. */
  private static Instant instant(ResultSet rs, String column) throws SQLException {
    OffsetDateTime value = rs.getObject(column, OffsetDateTime.class);
    return value == null ? null : value.toInstant();
  }

  /** Converts a nullable instant for TIMESTAMPTZ parameters. */
  private static OffsetDateTime utc(Instant instant) {
    return instant == null ? null : instant.atOffset(ZoneOffset.UTC);
  }
}
