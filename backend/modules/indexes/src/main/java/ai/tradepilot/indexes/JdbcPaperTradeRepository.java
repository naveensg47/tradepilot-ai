package ai.tradepilot.indexes;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** PostgreSQL implementation; owns table {@code index_paper_trade} (Flyway V87, V89). */
@Repository
public class JdbcPaperTradeRepository implements PaperTradeRepository {

  private final JdbcClient jdbc;
  private final JsonMapper json;

  /**
   * @param jdbc client bound to the application data source
   * @param json writes and reads the options of a trade
   */
  public JdbcPaperTradeRepository(JdbcClient jdbc, JsonMapper json) {
    this.jdbc = jdbc;
    this.json = json;
  }

  /** {@inheritDoc} */
  @Override
  public Optional<PaperTrade> add(PaperTrade t) {
    return jdbc.sql(
            """
            INSERT INTO index_paper_trade (market, type, side, reason, signal_at, opened_at,
                close_by, units, entry_index, stop_index, target_index, legs, max_loss, checked_to,
                gross, charges, strategy_id, strategy_name)
            VALUES (:market, :type, :side, :reason, :signalAt, :openedAt, :closeBy, :units, :entry,
                :stop, :target, :legs::jsonb, :maxLoss, :checkedTo, :gross, :charges,
                :strategyId, :strategyName)
            ON CONFLICT (market, type, signal_at) DO NOTHING RETURNING *
            """)
        .param("market", t.market())
        .param("type", t.type().name())
        .param("side", t.side().name())
        .param("reason", t.reason())
        .param("signalAt", utc(t.signalAt()))
        .param("openedAt", utc(t.openedAt()))
        .param("closeBy", utc(t.closeBy()))
        .param("units", t.units())
        .param("entry", t.entryIndex())
        .param("stop", t.stopIndex())
        .param("target", t.targetIndex())
        .param("legs", json.writeValueAsString(t.legs()))
        .param("maxLoss", t.maxLoss())
        .param("checkedTo", utc(t.checkedTo()))
        .param("gross", t.gross())
        .param("charges", t.charges())
        .param("strategyId", t.by() == null ? null : t.by().id())
        .param("strategyName", t.by() == null ? null : t.by().name())
        .query(this::row)
        .optional();
  }

  /** {@inheritDoc} */
  @Override
  public void update(PaperTrade t) {
    jdbc.sql(
            """
            UPDATE index_paper_trade SET legs = :legs::jsonb, checked_to = :checkedTo,
                closed_at = :closedAt, exit_index = :exit, exit_reason = :why, gross = :gross,
                charges = :charges WHERE id = :id
            """)
        .param("legs", json.writeValueAsString(t.legs()))
        .param("checkedTo", utc(t.checkedTo()))
        .param("closedAt", utc(t.closedAt()))
        .param("exit", t.exitIndex())
        .param("why", t.exitReason() == null ? null : t.exitReason().name())
        .param("gross", t.gross())
        .param("charges", t.charges())
        .param("id", t.id())
        .update();
  }

  /** {@inheritDoc} */
  @Override
  public List<PaperTrade> open() {
    return jdbc.sql("SELECT * FROM index_paper_trade WHERE closed_at IS NULL ORDER BY id")
        .query(this::row)
        .list();
  }

  /** {@inheritDoc} */
  @Override
  public List<PaperTrade> between(Instant from, Instant to) {
    return jdbc.sql(
            """
            SELECT * FROM index_paper_trade WHERE opened_at >= :from AND opened_at < :to
            ORDER BY opened_at DESC, id DESC
            """)
        .param("from", utc(from))
        .param("to", utc(to))
        .query(this::row)
        .list();
  }

  /** Maps one row. */
  private PaperTrade row(ResultSet rs, int n) throws SQLException {
    String why = rs.getString("exit_reason");
    String strategy = rs.getString("strategy_id");
    return new PaperTrade(
        rs.getLong("id"),
        rs.getString("market"),
        PaperType.valueOf(rs.getString("type")),
        Side.valueOf(rs.getString("side")),
        rs.getString("reason"),
        instant(rs, "signal_at"),
        instant(rs, "opened_at"),
        instant(rs, "close_by"),
        rs.getInt("units"),
        rs.getBigDecimal("entry_index"),
        rs.getBigDecimal("stop_index"),
        rs.getBigDecimal("target_index"),
        json.readValue(rs.getString("legs"), new TypeReference<List<OptionLeg>>() {}),
        rs.getBigDecimal("max_loss"),
        instant(rs, "checked_to"),
        instant(rs, "closed_at"),
        rs.getBigDecimal("exit_index"),
        why == null ? null : PaperTrade.ExitReason.valueOf(why),
        rs.getBigDecimal("gross"),
        rs.getBigDecimal("charges"),
        strategy == null ? null : new PaperTrade.By(strategy, rs.getString("strategy_name")));
  }

  /** A moment as the driver wants it, or null. */
  private static OffsetDateTime utc(Instant at) {
    return at == null ? null : at.atOffset(ZoneOffset.UTC);
  }

  /** A moment from a row, or null. */
  private static Instant instant(ResultSet rs, String column) throws SQLException {
    OffsetDateTime at = rs.getObject(column, OffsetDateTime.class);
    return at == null ? null : at.toInstant();
  }
}
