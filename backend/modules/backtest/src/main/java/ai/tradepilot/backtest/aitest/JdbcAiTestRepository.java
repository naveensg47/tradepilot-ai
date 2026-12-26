package ai.tradepilot.backtest.aitest;

import ai.tradepilot.analysis.judge.SetupJudgement;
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
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

/** {@link AiTestRepository} on PostgreSQL (tables of Flyway V74, ADR-0137). */
@Repository
public class JdbcAiTestRepository implements AiTestRepository {

  private static final String SELECT =
      """
      SELECT t.*,
             (SELECT coalesce(sum(coalesce(b.cost_usd, b.reserved_usd)), 0)
                FROM ai_test_batch b WHERE b.test_id = t.id) AS spent_usd,
             (SELECT count(*) FROM ai_test_answer a WHERE a.test_id = t.id) AS questions,
             (SELECT count(*) FROM ai_test_answer a
               WHERE a.test_id = t.id AND a.status = 'ANSWERED') AS answered,
             (SELECT count(*) FROM ai_test_answer a
               WHERE a.test_id = t.id AND a.status = 'FAILED') AS failed
        FROM ai_test t
      """;

  private final JdbcClient jdbc;
  private final JsonMapper json;

  /**
   * @param jdbc database access
   * @param json JSON mapper for the JSONB columns
   */
  public JdbcAiTestRepository(JdbcClient jdbc, JsonMapper json) {
    this.jdbc = jdbc;
    // Rows written before a number field existed must stay readable.
    this.json = json.rebuild().disable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES).build();
  }

  /** {@inheritDoc} */
  @Override
  public long create(
      UUID userId,
      AiTestRequest request,
      String model,
      BigDecimal estimatedUsd,
      BigDecimal maxUsd,
      Instant at) {
    return jdbc.sql(
            """
            INSERT INTO ai_test (user_id, status, request, model, estimated_usd, max_usd,
                                 started_at)
            VALUES (:user, 'PREPARING', CAST(:request AS JSONB), :model, :estimated, :max, :at)
            RETURNING id
            """)
        .param("user", userId)
        .param("request", json.writeValueAsString(request))
        .param("model", model)
        .param("estimated", estimatedUsd)
        .param("max", maxUsd)
        .param("at", utc(at))
        .query(Long.class)
        .single();
  }

  /** {@inheritDoc} */
  @Override
  public Optional<AiTest> active() {
    return jdbc.sql(SELECT + " WHERE t.status IN ('PREPARING', 'RUNNING')")
        .query((rs, row) -> test(rs))
        .optional();
  }

  /** {@inheritDoc} */
  @Override
  public Optional<AiTest> find(UUID userId, long id) {
    return jdbc.sql(SELECT + " WHERE t.id = :id AND t.user_id = :user")
        .param("id", id)
        .param("user", userId)
        .query((rs, row) -> test(rs))
        .optional();
  }

  /** {@inheritDoc} */
  @Override
  public List<AiTest> recent(UUID userId, int limit) {
    return jdbc.sql(SELECT + " WHERE t.user_id = :user ORDER BY t.id DESC LIMIT :limit")
        .param("user", userId)
        .param("limit", limit)
        .query((rs, row) -> test(rs))
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public void note(long id, String note) {
    jdbc.sql(
            "UPDATE ai_test SET note = :note"
                + " WHERE id = :id AND status IN ('PREPARING', 'RUNNING')")
        .param("note", note)
        .param("id", id)
        .update();
  }

  /** {@inheritDoc} */
  @Override
  @Transactional
  public void begin(long id, List<AiTestQuestion> questions) {
    int moved =
        jdbc.sql(
                "UPDATE ai_test SET status = 'RUNNING', note = NULL"
                    + " WHERE id = :id AND status = 'PREPARING'")
            .param("id", id)
            .update();
    if (moved == 0) {
      return; // stopped while it was being prepared
    }
    for (AiTestQuestion q : questions) {
      jdbc.sql(
              """
              INSERT INTO ai_test_answer (test_id, symbol, asked_moment, version, status, signal)
              VALUES (:test, :symbol, :at, :version, 'WAITING', CAST(:signal AS JSONB))
              """)
          .param("test", id)
          .param("symbol", q.symbol())
          .param("at", utc(q.at()))
          .param("version", q.version())
          .param("signal", q.signal() == null ? null : json.writeValueAsString(q.signal()))
          .update();
    }
  }

  /** {@inheritDoc} */
  @Override
  @Transactional
  public boolean finish(long id, AiTestStatus status, String note, Instant at) {
    int moved =
        jdbc.sql(
                """
                UPDATE ai_test SET status = :status, note = :note, finished_at = :at
                 WHERE id = :id AND status IN ('PREPARING', 'RUNNING')
                """)
            .param("status", status.name())
            .param("note", note)
            .param("at", utc(at))
            .param("id", id)
            .update();
    if (moved > 0) {
      jdbc.sql("DELETE FROM ai_test_answer WHERE test_id = :id AND status = 'WAITING'")
          .param("id", id)
          .update();
    }
    return moved > 0;
  }

  /** {@inheritDoc} */
  @Override
  public List<AiTestQuestion> waiting(long testId) {
    return jdbc.sql(
            "SELECT * FROM ai_test_answer WHERE test_id = :id AND status = 'WAITING' ORDER BY id")
        .param("id", testId)
        .query((rs, row) -> question(rs))
        .list();
  }

  /** {@inheritDoc} */
  @Override
  @Transactional
  public long openGroup(
      long testId, List<AiTestQuestion> questions, BigDecimal reservedUsd, Instant at) {
    long group =
        jdbc.sql(
                """
                INSERT INTO ai_test_batch (test_id, sent_at, questions, reserved_usd)
                VALUES (:test, :at, :count, :reserved) RETURNING id
                """)
            .param("test", testId)
            .param("at", utc(at))
            .param("count", questions.size())
            .param("reserved", reservedUsd)
            .query(Long.class)
            .single();
    jdbc.sql("UPDATE ai_test_answer SET status = 'ASKED', batch_id = :group WHERE id IN (:ids)")
        .param("group", group)
        .param("ids", questions.stream().map(AiTestQuestion::id).toList())
        .update();
    return group;
  }

  /** {@inheritDoc} */
  @Override
  public void sent(long groupId, String providerId) {
    jdbc.sql("UPDATE ai_test_batch SET provider_id = :provider WHERE id = :id")
        .param("provider", providerId)
        .param("id", groupId)
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public List<AiTestGroup> openGroups() {
    return jdbc.sql("SELECT * FROM ai_test_batch WHERE ended_at IS NULL ORDER BY id")
        .query((rs, row) ->
            new AiTestGroup(
                rs.getLong("id"),
                rs.getLong("test_id"),
                rs.getString("provider_id"),
                rs.getObject("sent_at", OffsetDateTime.class).toInstant(),
                rs.getBigDecimal("reserved_usd")))
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public List<AiTestQuestion> questionsOf(long groupId) {
    return jdbc.sql(
            "SELECT * FROM ai_test_answer WHERE batch_id = :id AND status = 'ASKED' ORDER BY id")
        .param("id", groupId)
        .query((rs, row) -> question(rs))
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public void answered(long questionId, SetupJudgement judgement, ReadScore score) {
    storeAnswer(questionId, judgement, score);
  }

  /** Stores an answer with its score as JSON. */
  private void storeAnswer(long questionId, SetupJudgement judgement, Object score) {
    jdbc.sql(
            """
            UPDATE ai_test_answer
               SET status = 'ANSWERED', judgement = CAST(:judgement AS JSONB),
                   score = CAST(:score AS JSONB)
             WHERE id = :id
            """)
        .param("judgement", json.writeValueAsString(judgement))
        .param("score", json.writeValueAsString(score))
        .param("id", questionId)
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public void failed(long questionId, String problem) {
    jdbc.sql("UPDATE ai_test_answer SET status = 'FAILED', problem = :problem WHERE id = :id")
        .param("problem", problem)
        .param("id", questionId)
        .update();
  }

  /** {@inheritDoc} */
  @Override
  @Transactional
  public void closeGroup(long groupId, BigDecimal costUsd, Instant at) {
    jdbc.sql("UPDATE ai_test_batch SET cost_usd = :cost, ended_at = :at WHERE id = :id")
        .param("cost", costUsd)
        .param("at", utc(at))
        .param("id", groupId)
        .update();
    jdbc.sql(
            """
            UPDATE ai_test_answer a SET status = 'WAITING', batch_id = NULL
              FROM ai_test t
             WHERE t.id = a.test_id AND t.status = 'RUNNING'
               AND a.batch_id = :id AND a.status = 'ASKED'
            """)
        .param("id", groupId)
        .update();
    jdbc.sql("DELETE FROM ai_test_answer WHERE batch_id = :id AND status = 'ASKED'")
        .param("id", groupId)
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public int unsentGroups(long testId) {
    return jdbc.sql(
            """
            SELECT count(*) FROM ai_test_batch
             WHERE test_id = :id AND ended_at IS NOT NULL AND provider_id IS NULL
            """)
        .param("id", testId)
        .query(Integer.class)
        .single();
  }

  /** {@inheritDoc} */
  @Override
  public List<Instant> usedMoments(String symbol, String model) {
    return jdbc.sql(
            """
            SELECT DISTINCT a.asked_moment FROM ai_test_answer a
              JOIN ai_test t ON t.id = a.test_id
             WHERE a.symbol = :symbol AND t.model = :model AND a.signal IS NULL
            """)
        .param("symbol", symbol)
        .param("model", model)
        .query((rs, row) -> rs.getObject(1, OffsetDateTime.class).toInstant())
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public List<Instant> newTo(UUID userId, String symbol, String model, List<String> versions) {
    return jdbc.sql(
            """
            SELECT a.asked_moment FROM ai_test_answer a
              JOIN ai_test t ON t.id = a.test_id
             WHERE a.symbol = :symbol AND t.model = :model AND t.user_id = :user
               AND a.signal IS NULL
             GROUP BY a.asked_moment
            HAVING bool_or(a.status = 'ANSWERED') AND NOT bool_or(a.version IN (:versions))
             ORDER BY a.asked_moment
            """)
        .param("symbol", symbol)
        .param("model", model)
        .param("user", userId)
        .param("versions", versions)
        .query((rs, row) -> rs.getObject(1, OffsetDateTime.class).toInstant())
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public List<Instant> usedSignals(String symbol, String model) {
    return jdbc.sql(
            """
            SELECT DISTINCT a.asked_moment FROM ai_test_answer a
              JOIN ai_test t ON t.id = a.test_id
             WHERE a.symbol = :symbol AND t.model = :model AND a.signal IS NOT NULL
            """)
        .param("symbol", symbol)
        .param("model", model)
        .query((rs, row) -> rs.getObject(1, OffsetDateTime.class).toInstant())
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public void signalAnswered(long questionId, SetupJudgement judgement, SignalScore score) {
    storeAnswer(questionId, judgement, score);
  }

  /** {@inheritDoc} */
  @Override
  public List<SignalScore> signalScores(UUID userId, String model, String version) {
    return jdbc.sql(
            """
            SELECT a.score FROM ai_test_answer a
              JOIN ai_test t ON t.id = a.test_id
             WHERE t.user_id = :user AND t.model = :model AND a.version = :version
               AND a.status = 'ANSWERED' AND a.signal IS NOT NULL
             ORDER BY a.id
            """)
        .param("user", userId)
        .param("model", model)
        .param("version", version)
        .query((rs, row) -> json.readValue(rs.getString("score"), SignalScore.class))
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public List<Scoreboard.Scored> scored(UUID userId, String model) {
    return jdbc.sql(
            """
            SELECT a.symbol, a.asked_moment, a.version, a.score FROM ai_test_answer a
              JOIN ai_test t ON t.id = a.test_id
             WHERE t.user_id = :user AND t.model = :model AND a.status = 'ANSWERED'
               AND a.signal IS NULL
             ORDER BY a.id
            """)
        .param("user", userId)
        .param("model", model)
        .query((rs, row) ->
            new Scoreboard.Scored(
                rs.getString("symbol")
                    + " "
                    + rs.getObject("asked_moment", OffsetDateTime.class).toInstant(),
                rs.getString("version"),
                json.readValue(rs.getString("score"), ReadScore.class)))
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public Optional<BigDecimal> averageCost(String model, int least) {
    return jdbc.sql(
            """
            SELECT sum(b.cost_usd) / sum(b.questions) FROM ai_test_batch b
              JOIN ai_test t ON t.id = b.test_id
             WHERE t.model = :model AND b.ended_at IS NOT NULL AND b.provider_id IS NOT NULL
               AND b.cost_usd > 0
            HAVING sum(b.questions) >= :least
            """)
        .param("model", model)
        .param("least", least)
        .query(BigDecimal.class)
        .optional();
  }

  private AiTest test(ResultSet rs) throws SQLException {
    OffsetDateTime finished = rs.getObject("finished_at", OffsetDateTime.class);
    return new AiTest(
        rs.getLong("id"),
        rs.getObject("user_id", UUID.class),
        AiTestStatus.valueOf(rs.getString("status")),
        json.readValue(rs.getString("request"), AiTestRequest.class),
        rs.getString("model"),
        rs.getString("note"),
        rs.getBigDecimal("estimated_usd"),
        rs.getBigDecimal("max_usd"),
        rs.getBigDecimal("spent_usd"),
        rs.getInt("questions"),
        rs.getInt("answered"),
        rs.getInt("failed"),
        rs.getObject("started_at", OffsetDateTime.class).toInstant(),
        finished == null ? null : finished.toInstant());
  }

  private AiTestQuestion question(ResultSet rs) throws SQLException {
    String signal = rs.getString("signal");
    return new AiTestQuestion(
        rs.getLong("id"),
        rs.getLong("test_id"),
        rs.getString("symbol"),
        rs.getObject("asked_moment", OffsetDateTime.class).toInstant(),
        rs.getString("version"),
        signal == null ? null : json.readValue(signal, PastSignal.class));
  }

  private static OffsetDateTime utc(Instant instant) {
    return instant.atOffset(ZoneOffset.UTC);
  }
}
