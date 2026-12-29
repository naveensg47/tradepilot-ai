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

/**
 * Builds the forward evidence report (ADR-0102, ADR-0105, ADR-0107, ADR-0108) for one trader and
 * instrument: observation groups by session and regime, capture health, the trader's own checks,
 * timing and paths, and the shadow ranking's paper filter. Read-only; account figures come only
 * from the caller's own pre-trade checks.
 */
@Service
public class ForwardReports {
  private final JdbcClient db;
  private final JsonMapper json;
  private final Clock clock;
  private final int minPairs, minChanges;

  /**
   * @param db database access
   * @param json snapshot reading
   * @param clock time source
   * @param minPairs scored pairs needed before a comparison is reported as mature
   * @param minChanges changed decisions needed before a comparison is reported as mature
   */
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

  /**
   * The report over the last {@code days} days.
   *
   * @param user the signed-in trader
   * @param symbol instrument
   * @param days window length
   * @return the report
   */
  public ForwardReport report(UUID user, String symbol, int days) {
    Instant now = clock.instant();
    var since = Timestamp.from(now.minusSeconds(days * 86400L));
    var samples =
        db.sql(
                """
                SELECT f.decision_id,f.snapshot,f.outcome,f.captured_at,
                a.id IS NOT NULL linked,a.skip_reason='MARKET_CLOSED' closed,f.selection,f.entry_at,f.resolved_at
                FROM forward_evidence f LEFT JOIN analysis_run a ON a.id=f.decision_id
                AND a.symbol=f.symbol AND a.timeframe='5m'
                AND a.candle_open_time=f.entry_at-interval '10 minutes'
                WHERE f.symbol=? AND f.captured_at>=? AND f.captured_at<=? ORDER BY f.entry_at
                """)
            .params(symbol, since, Timestamp.from(now))
            .query((r, i) ->
                new Sample(
                    new Observation(
                        r.getObject(1, Long.class),
                        json.readValue(r.getString(2), Snapshot.class),
                        r.getString(3) == null
                            ? null
                            : json.readValue(r.getString(3), Outcome.class)),
                    r.getTimestamp(4).toInstant().getEpochSecond(),
                    r.getBoolean(5),
                    r.getBoolean(6),
                    r.getString(7) == null
                        ? null
                        : json.readValue(r.getString(7), ShadowSelection.class),
                    r.getTimestamp(8).toInstant().getEpochSecond(),
                    r.getTimestamp(9) == null ? null : r.getTimestamp(9).toInstant()))
            .list();
    var rows = samples.stream().map(Sample::row).toList();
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
    var rolling = RollingReview.calculate(rows, now.getEpochSecond(), days);
    var evidence = paper(user, symbol, since, Timestamp.from(now));
    var health = health(samples, symbol, now);
    var adaptive =
        AdaptiveReview.build(
            samples.stream()
                .map(x ->
                    new AdaptiveReview.Entry(
                        x.entry(), x.resolved(), new ShadowReview.Input(x.row(), x.selection())))
                .toList(),
            evidence.signals(),
            rolling,
            now,
            minPairs,
            minChanges,
            health);
    var review =
        ShadowReview.build(
            samples.stream().map(x -> new ShadowReview.Input(x.row(), x.selection())).toList(),
            rolling,
            now.getEpochSecond(),
            minPairs,
            minChanges,
            evidence.original());
    return new ForwardReport(
        symbol,
        days,
        now.getEpochSecond(),
        minPairs,
        minChanges,
        groups,
        recent,
        account(user, symbol, since),
        health,
        paths(user, symbol, since, now),
        rolling,
        timing(user, symbol, since, Timestamp.from(now)),
        review,
        adaptive);
  }

  /** The shadow pick as a filter on the trader's own closed paper signals in the window. */
  private record Evidence(ShadowReview.Paper original, List<AdaptiveReview.Signal> signals) {}

  private Evidence paper(UUID user, String symbol, Timestamp since, Timestamp now) {
    record Match(Check check, boolean keep, long entry) {}
    var matches =
        db.sql(
                """
                SELECT s.result_r::float8,s.risk_per_unit,s.direction,s.entry_price,s.exit_price,s.activated_at,s.closed_at,
                f.selection->>'choice' IN ('SWEEP','BREAKOUT') AND (f.selection->>'side')::int=CASE WHEN s.direction='LONG' THEN 1 ELSE -1 END,f.entry_at
                FROM forward_evidence f JOIN analysis_run a ON a.id=f.decision_id AND a.symbol=f.symbol
                AND a.timeframe='5m' AND a.candle_open_time=f.entry_at-interval '10 minutes'
                JOIN signal s ON s.analysis_run_id=a.id AND s.symbol=f.symbol AND s.timeframe='5m'
                WHERE f.symbol=? AND f.captured_at>=? AND f.selection->>'version'='1'
                AND s.activated_at>=f.entry_at AND s.activated_at<f.entry_at+interval '5 minutes'
                AND s.closed_at BETWEEN s.activated_at AND ? AND s.status IN ('STOPPED','TARGET_HIT','TIMED_OUT')
                AND s.result_r IS NOT NULL AND s.risk_per_unit>0 AND s.exit_price>0
                AND EXISTS(SELECT 1 FROM pre_trade_check c WHERE c.decision_id=a.id AND c.user_id=?
                AND c.allowed AND c.trading_mode='PAPER' AND c.checked_at<=s.activated_at)
                ORDER BY s.closed_at,s.id
                """)
            .params(symbol, since, now, user)
            .query((r, i) ->
                new Match(
                    new Check(
                        true,
                        false,
                        false,
                        r.getDouble(1),
                        r.getDouble(2),
                        "LONG".equals(r.getString(3)) ? 1 : -1,
                        r.getDouble(4),
                        r.getDouble(5),
                        r.getTimestamp(6),
                        r.getTimestamp(7)),
                    r.getBoolean(8),
                    r.getTimestamp(9).toInstant().getEpochSecond()))
            .list();
    var costs = ForwardModel.costs(symbol);
    List<AdaptiveReview.Signal> signals = new ArrayList<>();
    int kept = 0;
    double all = 0, filtered = 0, stress = 0;
    for (var m : matches) {
      double net = m.check().net(costs);
      all += net;
      if (m.keep()) {
        kept++;
        filtered += net;
        double stressed = m.check().net(costs.stressed(1.5));
        stress += stressed;
        signals.add(new AdaptiveReview.Signal(m.entry(), net, stressed));
      }
    }
    int n = matches.size();
    return new Evidence(
        new ShadowReview.Paper(
            n,
            kept,
            ForwardReport.mean(all, n),
            ForwardReport.mean(filtered, n),
            ForwardReport.mean(stress, n)),
        signals);
  }

  /** Seconds from decision to check to fill for the trader's own checks, as of now. */
  private List<ForwardReport.Timing> timing(
      UUID user, String symbol, Timestamp since, Timestamp now) {
    return db.sql(
"""
WITH sources AS (
 SELECT DISTINCT f.decision_id, a.decided_at, f.symbol
 FROM forward_evidence f JOIN analysis_run a ON a.id=f.decision_id AND a.symbol=f.symbol
 AND a.timeframe='5m' AND a.candle_open_time=f.entry_at-interval '10 minutes'
 WHERE f.symbol=? AND f.entry_at>=? AND f.entry_at<?
), links AS (
 SELECT 'direct' route, decision_id, decided_at, symbol FROM sources
 UNION
 SELECT 'plan',r.fired_decision_id,s.decided_at,s.symbol FROM sources s JOIN ready_trade r
 ON r.source_decision_id=s.decision_id AND r.symbol=s.symbol
 WHERE r.re_entry_of_trade IS NULL AND r.fired_decision_id IS NOT NULL
), checks AS (
 SELECT l.route,CASE WHEN bool_or(t.venue='LIVE') THEN 'LIVE' ELSE c.trading_mode END trading_mode,c.id,c.allowed,l.decided_at,c.checked_at,
 CASE WHEN c.allowed THEN min(coalesce(t.opened_at,s.activated_at)) END AS filled,
 bool_or(coalesce(t.status,s.status)='EXPIRED') expired,
 max(s.result_r) FILTER(WHERE c.allowed AND s.activated_at>=c.checked_at AND s.closed_at BETWEEN s.activated_at AND ?
 AND s.status IN ('STOPPED','TARGET_HIT','TIMED_OUT')) paper_r,
 sum(t.pnl) FILTER(WHERE t.status='CLOSED') pnl
 FROM links l JOIN pre_trade_check c ON c.decision_id=l.decision_id
 LEFT JOIN trade t ON t.pre_trade_check_id=c.id AND t.user_id=c.user_id
 AND c.trading_mode='EXCHANGE' AND t.symbol=l.symbol AND (t.opened_at IS NULL OR t.opened_at<=?)
 LEFT JOIN signal s ON c.trading_mode='PAPER' AND s.analysis_run_id=c.decision_id
 AND s.symbol=l.symbol AND s.timeframe='5m' AND (s.activated_at IS NULL OR s.activated_at<=?)
 WHERE c.user_id=? AND c.checked_at<=?
 GROUP BY l.route,c.trading_mode,c.id,c.allowed,l.decided_at,c.checked_at
)
SELECT route,trading_mode,CASE WHEN NOT allowed THEN 'blocked' WHEN filled IS NULL THEN
 CASE WHEN expired THEN 'expired' ELSE 'unfilled' END
 WHEN filled<checked_at OR checked_at<decided_at THEN 'clock_error'
 WHEN filled-checked_at>interval '1 minute' THEN 'over_60s' ELSE 'within_60s' END AS result,
 count(*) samples,count(paper_r) paper_closed,sum(paper_r)::double precision paper_r,count(pnl) exchange_closed,sum(pnl)::double precision realized,
 percentile_cont(0.5) WITHIN GROUP (ORDER BY extract(epoch FROM checked_at-decided_at))
 FILTER(WHERE checked_at>=decided_at) decision_check_s,
 percentile_cont(0.95) WITHIN GROUP (ORDER BY extract(epoch FROM filled-checked_at))
 FILTER(WHERE filled>=checked_at) check_fill_p95_s,
 percentile_cont(0.5) WITHIN GROUP (ORDER BY extract(epoch FROM filled-decided_at))
 FILTER(WHERE filled>=checked_at AND checked_at>=decided_at) decision_fill_s
FROM checks GROUP BY 1,2,3 ORDER BY 1,2,3;
""")
        .params(symbol, since, now, now, now, now, user, now)
        .query((r, i) ->
            new ForwardReport.Timing(
                r.getString(1),
                r.getString(2),
                r.getString(3),
                r.getInt(4),
                r.getInt(5),
                r.getObject(6, Double.class),
                r.getInt(7),
                r.getObject(8, Double.class),
                r.getObject(9, Double.class),
                r.getObject(10, Double.class),
                r.getObject(11, Double.class)))
        .list();
  }

  /** How the trader's checks ended (blocked, allowed, opened, closed) by AI verdict and route. */
  private List<ForwardReport.Path> paths(UUID user, String symbol, Timestamp since, Instant now) {
    return db.sql(
            """
            WITH sources AS (
             SELECT decision_id, CASE snapshot->>'ai' WHEN '0' THEN 'DECLINE'
              WHEN '1' THEN 'LONG' WHEN '-1' THEN 'SHORT' ELSE 'ABSENT' END verdict
             FROM forward_evidence WHERE symbol=? AND captured_at BETWEEN ? AND ? AND decision_id IS NOT NULL
            ), links AS (
             SELECT verdict,'DIRECT' route, decision_id FROM sources
             UNION
             SELECT s.verdict,'PLAN',r.fired_decision_id FROM sources s JOIN ready_trade r
             ON r.source_decision_id=s.decision_id AND r.symbol=? AND r.re_entry_of_trade IS NULL
             WHERE r.fired_decision_id IS NOT NULL
            )
            SELECT l.verdict,l.route,CASE WHEN t.venue='LIVE' THEN 'LIVE' ELSE c.trading_mode END,
             count(distinct c.id),
             count(distinct c.id) FILTER(WHERE c.allowed),
             count(distinct c.id) FILTER(WHERE t.opened_at IS NOT NULL),
             count(distinct c.id) FILTER(WHERE t.status='CLOSED')
            FROM links l JOIN pre_trade_check c ON c.decision_id=l.decision_id AND c.user_id=?
            LEFT JOIN trade t ON t.pre_trade_check_id=c.id AND t.user_id=c.user_id
            WHERE c.checked_at<=? GROUP BY 1,2,3 ORDER BY 1,2,3
            """)
        .params(symbol, since, Timestamp.from(now), symbol, user, Timestamp.from(now))
        .query((r, i) ->
            new ForwardReport.Path(
                r.getString(1),
                r.getString(2),
                r.getString(3),
                r.getInt(4),
                r.getInt(5),
                r.getInt(6),
                r.getInt(7)))
        .list();
  }

  private record Sample(
      Observation row,
      long captured,
      boolean linked,
      boolean closed,
      ShadowSelection selection,
      long entry,
      Instant resolved) {}

  /** Whether capture and resolution are keeping up, from the observations in the window. */
  private ForwardReport.Health health(List<Sample> samples, String symbol, Instant now) {
    Long lastBar =
        db.sql(
                """
                SELECT open_time FROM candle WHERE symbol=? AND timeframe='5m'
                AND open_time<=? ORDER BY open_time DESC LIMIT 1
                """)
            .params(symbol, Timestamp.from(now.minusSeconds(300)))
            .query((r, i) -> r.getTimestamp(1).toInstant().getEpochSecond() + 300)
            .optional()
            .orElse(null);
    Long lastCapture = null, lastVerdict = null;
    int closed = 0, missing = 0, other = 0, maturing = 0, retry = 0, overdue = 0;
    for (var s : samples) {
      lastCapture = s.captured();
      var row = s.row();
      // A linked skip can explain an absence, but never replace a frozen verdict.
      if (row.forecast().ai() != null) lastVerdict = s.captured();
      else if (!s.linked()) missing++;
      else if (s.closed()) closed++;
      else other++;
      if (row.outcome() == null) {
        long age = now.getEpochSecond() - row.forecast().entry();
        if (age < 3600) maturing++;
        else if (age < 7200) retry++;
        else overdue++;
      }
    }
    return new ForwardReport.Health(
        lastCapture, lastBar, lastVerdict, closed, missing, other, maturing, retry, overdue);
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

  /** The trader's own accepted, blocked and closed checks linked to observations. */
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
