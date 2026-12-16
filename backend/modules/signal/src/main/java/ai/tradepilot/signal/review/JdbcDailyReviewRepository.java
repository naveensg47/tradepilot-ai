package ai.tradepilot.signal.review;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * PostgreSQL implementation of {@link DailyReviewRepository} on table {@code daily_review}. Why the
 * table exists is documented on {@link DailyReview}. Lessons are stored one per line.
 */
@Repository
public class JdbcDailyReviewRepository implements DailyReviewRepository {

  private final JdbcClient jdbc;

  /**
   * @param jdbc client bound to the application data source
   */
  public JdbcDailyReviewRepository(JdbcClient jdbc) {
    this.jdbc = jdbc;
  }

  /** {@inheritDoc} */
  @Override
  public DailyReview save(DailyReview r) {
    long id =
        jdbc.sql(
                """
                INSERT INTO daily_review (review_date, zone, window_start, window_end, calls, wins,
                    losses, net_points, summary, lessons, lessons_by_ai, report, facts, ai_model,
                    ai_input_tokens, ai_output_tokens, created_at, shared_safe)
                VALUES (:day, :zone, :start, :end, :calls, :wins, :losses, :net, :summary,
                    :lessons, :byAi, :report, :facts, :model, :input, :output, :created, TRUE)
                ON CONFLICT (review_date) DO UPDATE SET shared_safe = TRUE, zone = EXCLUDED.zone,
                    window_start = EXCLUDED.window_start, window_end = EXCLUDED.window_end,
                    calls = EXCLUDED.calls, wins = EXCLUDED.wins, losses = EXCLUDED.losses,
                    net_points = EXCLUDED.net_points, summary = EXCLUDED.summary,
                    lessons = EXCLUDED.lessons, lessons_by_ai = EXCLUDED.lessons_by_ai,
                    report = EXCLUDED.report, facts = EXCLUDED.facts,
                    ai_model = EXCLUDED.ai_model,
                    ai_input_tokens = daily_review.ai_input_tokens + EXCLUDED.ai_input_tokens,
                    ai_output_tokens = daily_review.ai_output_tokens + EXCLUDED.ai_output_tokens,
                    created_at = EXCLUDED.created_at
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
            .query(Long.class)
            .single();
    return find(r.reviewDate()).orElseThrow(() -> new IllegalStateException("review " + id));
  }

  /** {@inheritDoc} */
  @Override
  public Optional<DailyReview> find(LocalDate day) {
    return jdbc.sql("SELECT * FROM daily_review WHERE shared_safe AND review_date = :day")
        .param("day", day)
        .query(JdbcDailyReviewRepository::map)
        .optional();
  }

  /** {@inheritDoc} */
  @Override
  public Optional<DailyReview> latest() {
    return jdbc.sql(
            "SELECT * FROM daily_review WHERE shared_safe ORDER BY review_date DESC LIMIT 1")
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
        instant(rs, "created_at"));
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
