package ai.tradepilot.backtest.forward;

import ai.tradepilot.backtest.forward.ForwardModel.Outcome;
import ai.tradepilot.backtest.forward.ForwardModel.Snapshot;
import ai.tradepilot.backtest.forward.ForwardReport.Account;
import ai.tradepilot.backtest.forward.ForwardReport.Group;
import ai.tradepilot.backtest.forward.ForwardReport.Observation;
import ai.tradepilot.backtest.research.engine.CostModel;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

@Service
public class ForwardReports {
  private final JdbcClient db;
  private final JsonMapper json;
  private final Clock clock;
  private final int minPairs, minChanges;

  public ForwardReports(
      JdbcClient db,
      JsonMapper json,
      Clock clock,
      @Value("${tradepilot.forward.min-pairs:100}") int minPairs,
      @Value("${tradepilot.forward.min-changes:30}") int minChanges) {
    this.db = db;
    this.json = json;
    this.clock = clock;
    this.minPairs = Math.max(1, minPairs);
    this.minChanges = Math.max(1, minChanges);
  }

  public ForwardReport report(UUID user, String symbol, int days) {
    Instant now = clock.instant();
    var since = Timestamp.from(now.minusSeconds(days * 86400L));
    var rows =
        db.sql(
                """
                SELECT decision_id,snapshot,outcome FROM forward_evidence
                WHERE symbol=? AND captured_at>=? AND captured_at<=? ORDER BY entry_at
                """)
            .params(symbol, since, Timestamp.from(now))
            .query((r, i) ->
                new Observation(
                    r.getObject(1, Long.class),
                    json.readValue(r.getString(2), Snapshot.class),
                    r.getString(3) == null ? null : json.readValue(r.getString(3), Outcome.class)))
            .list();
    List<Group> groups = new ArrayList<>();
    groups.add(
        ForwardReport.aggregate(
            "overall", "All", rows, minPairs, minChanges, now.getEpochSecond()));
    for (String dim : List.of("session", "regime")) {
      rows.stream()
          .collect(
              Collectors.groupingBy(
                  x -> dim.equals("session") ? x.forecast().session() : x.forecast().regime(),
                  TreeMap::new,
                  Collectors.toList()))
          .forEach((k, v) ->
              groups.add(
                  ForwardReport.aggregate(dim, k, v, minPairs, minChanges, now.getEpochSecond())));
    }
    var recent = rows.reversed().stream().limit(80).toList();
    return new ForwardReport(
        symbol,
        days,
        now.getEpochSecond(),
        minPairs,
        minChanges,
        groups,
        recent,
        account(user, symbol, since));
  }

  private record Check(
      boolean allowed,
      boolean missed,
      boolean expired,
      Double result,
      double risk,
      int side,
      double entry,
      double exit,
      Timestamp activated,
      Timestamp closed) {
    double net(CostModel costs) {
      double friction =
          2 * costs.marketFillCost()
              + costs.fee(entry, false)
              + costs.fee(exit, false)
              + costs
                  .funding()
                  .paid(
                      side,
                      activated.toInstant().getEpochSecond(),
                      closed.toInstant().getEpochSecond(),
                      entry);
      return result - friction / risk;
    }
  }

  private Account account(UUID user, String symbol, Timestamp since) {
    var checks =
        db.sql(
                """
                SELECT c.allowed,EXISTS(SELECT 1 FROM trade t WHERE t.user_id=c.user_id
                AND t.pre_trade_check_id=c.id AND t.status='EXPIRED' AND t.opened_at IS NULL) missed,
                c.trading_mode='PAPER' AND s.status='EXPIRED' expired,
                CASE WHEN c.trading_mode='PAPER' AND c.checked_at<=s.activated_at AND s.closed_at IS NOT NULL
                AND s.status IN ('STOPPED','TARGET_HIT','TIMED_OUT') AND s.risk_per_unit>0 AND s.exit_price>0
                THEN s.result_r::double precision END result,s.risk_per_unit,s.direction,s.entry_price,s.exit_price,s.activated_at,s.closed_at
                FROM pre_trade_check c JOIN signal s ON s.analysis_run_id=c.decision_id
                WHERE c.user_id=? AND s.symbol=? AND c.checked_at>=? AND s.timeframe='5m'
                """)
            .params(user, symbol, since)
            .query((r, i) ->
                new Check(
                    r.getBoolean(1),
                    r.getBoolean(2),
                    r.getBoolean(3),
                    r.getObject(4, Double.class),
                    r.getDouble(5),
                    "LONG".equals(r.getString(6)) ? 1 : -1,
                    r.getDouble(7),
                    r.getDouble(8),
                    r.getTimestamp(9),
                    r.getTimestamp(10)))
            .list();
    var plans =
        db.sql(
                """
                SELECT count(*) FILTER(WHERE status='EXPIRED'),count(*) FILTER(WHERE status='STOPPED_OUT_FIRST')
                FROM ready_trade WHERE symbol=? AND created_at>=?
                """)
            .params(symbol, since)
            .query((r, i) -> new int[] {r.getInt(1), r.getInt(2)})
            .single();
    var costs = ForwardModel.costs(symbol);
    int accepted = 0, missed = 0, expired = 0, n = 0;
    double gross = 0, net = 0, stress = 0;
    for (var c : checks) {
      if (!c.allowed()) continue;
      accepted++;
      if (c.missed()) missed++;
      if (c.expired()) expired++;
      if (c.result() != null) {
        n++;
        gross += c.result();
        net += c.net(costs);
        stress += c.net(costs.stressed(1.5));
      }
    }
    return new Account(
        accepted,
        checks.size() - accepted,
        missed,
        expired,
        n,
        ForwardReport.mean(gross, n),
        ForwardReport.mean(net, n),
        ForwardReport.mean(stress, n),
        plans[0],
        plans[1]);
  }
}
