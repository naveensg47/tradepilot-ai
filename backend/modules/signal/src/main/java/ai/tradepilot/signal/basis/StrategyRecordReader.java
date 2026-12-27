package ai.tradepilot.signal.basis;

import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.common.strategy.StrategyNickname;
import ai.tradepilot.signal.basis.StrategyRecord.Source;
import ai.tradepilot.signal.style.SignalTypes;
import java.math.BigDecimal;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

/**
 * Adds up an account's closed trades per strategy (ADR-0139 amendment 1). Worked out from the
 * stored trades each time, so trades made before this existed count too.
 */
@Repository
public class StrategyRecordReader {

  private final JdbcClient jdbc;
  private final SignalTypes types;

  /**
   * @param jdbc database access
   * @param types trade type of each signal, also for those from before types were stored
   */
  public StrategyRecordReader(JdbcClient jdbc, SignalTypes types) {
    this.jdbc = jdbc;
    this.types = types;
  }

  /**
   * One closed trade with what it was based on.
   *
   * @param decisionId the decision behind it
   * @param symbol market
   * @param pnl result after fees
   * @param setup the setup type
   * @param adoptedStyle the adopted strategy's trade type, or {@code null} for other trades
   * @param strategyKey its fingerprint, the playbook's for a playbook part, or {@code null}
   */
  private record Closed(
      long decisionId,
      String symbol,
      BigDecimal pnl,
      SetupType setup,
      TradingStyle adoptedStyle,
      String strategyKey) {}

  /**
   * What makes two trades the same strategy. The fingerprint and not the name, because two
   * strategies can share a name.
   */
  private record Key(String strategy, Source source, String symbol, TradingStyle style) {}

  /**
   * The record of every strategy that has a closed trade on one Delta account.
   *
   * @param userId the account
   * @param venue which Delta account's trades (ADR-0153)
   * @return one entry per strategy, market and trade type, most money made first
   */
  public List<StrategyRecord> all(UUID userId, ExchangeVenue venue) {
    List<Closed> closed =
        jdbc.sql(
                """
                SELECT t.decision_id, t.symbol, t.pnl, s.setup_type, a.style,
                  COALESCE(a.playbook_id, a.candidate_id) AS strategy_key
                FROM trade t
                JOIN signal s ON s.analysis_run_id = t.decision_id
                LEFT JOIN adopted_strategy a ON a.id = s.adopted_strategy_id
                WHERE t.user_id = :user AND t.venue = :venue AND t.status = 'CLOSED'
                  AND t.pnl IS NOT NULL
                """)
            .param("user", userId)
            .param("venue", venue.name())
            .query(StrategyRecordReader::closed)
            .list();
    Map<Long, SignalTypes.SignalType> typeOf =
        types.byDecision(closed.stream().map(Closed::decisionId).distinct().toList());
    Map<Key, StrategyRecord> records = new HashMap<>();
    for (Closed trade : closed) {
      SignalTypes.SignalType type = typeOf.get(trade.decisionId());
      StrategyRecord one = single(trade, type == null ? null : type.style());
      records.merge(key(trade, one), one, StrategyRecordReader::plus);
    }
    return records.values().stream()
        .sorted(
            Comparator.comparing(StrategyRecord::pnl)
                .reversed()
                .thenComparing(StrategyRecord::name)
                .thenComparing(StrategyRecord::symbol))
        .toList();
  }

  /** Maps one row. */
  private static Closed closed(ResultSet rs, int row) throws SQLException {
    String style = rs.getString("style");
    return new Closed(
        rs.getLong("decision_id"),
        rs.getString("symbol"),
        rs.getBigDecimal("pnl"),
        SetupType.valueOf(rs.getString("setup_type")),
        style == null ? null : TradingStyle.valueOf(style),
        rs.getString("strategy_key"));
  }

  /** The record of one trade alone. */
  private static StrategyRecord single(Closed trade, TradingStyle signalStyle) {
    boolean adopted = trade.strategyKey() != null;
    TradingStyle style = adopted ? trade.adoptedStyle() : signalStyle;
    Source source =
        adopted ? Source.ADOPTED : trade.setup().byFixedRule() ? Source.FIXED_RULE : Source.AI;
    StrategyName setup = StrategyName.of(trade.setup());
    String name =
        adopted
            ? StrategyNickname.of(style, trade.strategyKey())
            : setup == null ? "No clear setup" : setup.name();
    return new StrategyRecord(
        name, source, trade.symbol(), style, 1, trade.pnl().signum() > 0 ? 1 : 0, trade.pnl());
  }

  /** What a trade is counted under. */
  private static Key key(Closed trade, StrategyRecord one) {
    String strategy = trade.strategyKey() != null ? trade.strategyKey() : trade.setup().name();
    return new Key(strategy, one.source(), one.symbol(), one.style());
  }

  /** Two records of the same strategy together. */
  private static StrategyRecord plus(StrategyRecord a, StrategyRecord b) {
    return new StrategyRecord(
        a.name(),
        a.source(),
        a.symbol(),
        a.style(),
        a.trades() + b.trades(),
        a.wins() + b.wins(),
        a.pnl().add(b.pnl()));
  }
}
