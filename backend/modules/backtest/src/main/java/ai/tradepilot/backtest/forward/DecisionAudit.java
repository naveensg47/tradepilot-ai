package ai.tradepilot.backtest.forward;

import ai.tradepilot.backtest.forward.RecoveryReplay.Bar;
import ai.tradepilot.backtest.forward.RecoveryReplay.Trial;
import ai.tradepilot.backtest.forward.RecoveryReplay.Watch;
import ai.tradepilot.common.exchange.ExchangeVenue;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

/** Bounded, read-only review of frozen observations and the caller's own executions. */
@Service
public class DecisionAudit {
  private final JdbcClient db;
  private final Clock clock;
  private final AuditSchedule schedule;

  /** Uses the application clock for the entire report. */
  public DecisionAudit(JdbcClient db, AuditSchedule schedule, Clock clock) {
    this.db = db;
    this.clock = clock;
    this.schedule = schedule;
  }

  /** Five-minute close including the distinction between missing prices and missing reads. */
  public record Slot(long time, String state, String gate, Long id, Long decided, Integer ai) {}

  /** Net settlement amounts and price excursions on complete bars within the position. */
  public record Fill(
      long id,
      String venue,
      String setup,
      String regime,
      String style,
      String side,
      long opened,
      long closed,
      double delay,
      double net,
      double fees,
      String reason,
      Double favorable,
      Double adverse,
      Double move,
      Double entryDrift,
      Double afterExit) {}

  /** Windows in seconds since epoch. The most recent slot has a one-bar processing allowance. */
  public record Report(
      String symbol,
      long asOf,
      long nextClose,
      List<Slot> slots,
      List<Trial> trials,
      List<Fill> fills,
      int eligible,
      int unavailable,
      int exposed) {}

  private record Read(long id, long decided, String gate, Integer ai) {}

  private record Position(long start, Long end) {}

  private static Timestamp stamp(long t) {
    return Timestamp.from(Instant.ofEpochSecond(t));
  }

  /** Builds a single consistent snapshot. This is never called by execution. */
  @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
  public Report report(UUID user, String symbol, int days, ExchangeVenue venue) {
    long now = clock.instant().getEpochSecond(),
        end = now / 300 * 300,
        from =
            Instant.ofEpochSecond(now)
                .atZone(java.time.ZoneId.of("Asia/Kolkata"))
                .toLocalDate()
                .minusDays(days - 1L)
                .atStartOfDay(java.time.ZoneId.of("Asia/Kolkata"))
                .toEpochSecond();
    var bars = new TreeMap<Long, Bar>();
    db.sql(
            """
            SELECT open_time,open,high,low,close FROM candle
            WHERE symbol=? AND timeframe='5m' AND open_time>=? AND open_time<?
            """)
        .params(symbol, stamp(from - 600), stamp(end))
        .query((r, i) ->
            new Bar(
                r.getTimestamp(1).toInstant().getEpochSecond(),
                r.getDouble(2),
                r.getDouble(3),
                r.getDouble(4),
                r.getDouble(5)))
        .list()
        .forEach(b -> bars.put(b.time(), b));
    var reads = new HashMap<Long, Read>();
    db.sql(
            """
            SELECT a.id,candle_open_time,decided_at,coalesce(skip_reason,outcome),
            CASE WHEN ai_judgement->>'trade'='false' THEN 0 WHEN ai_judgement->>'trade'='true'
            THEN CASE ai_judgement->>'direction' WHEN 'SHORT' THEN -1 WHEN 'LONG' THEN 1 END END
            FROM analysis_run a WHERE symbol=? AND timeframe='5m' AND candle_open_time>=?
            AND candle_open_time<? AND decided_at<=?
            AND candle_open_time=date_bin('5 minutes',candle_open_time,timestamptz '2000-01-01 UTC')
            AND NOT EXISTS(SELECT FROM ready_trade r WHERE r.fired_decision_id=a.id)
            ORDER BY decided_at,id
            """)
        .params(symbol, stamp(from), stamp(end), stamp(now))
        .query((r, i) ->
            Map.entry(
                r.getTimestamp(2).toInstant().getEpochSecond() + 300,
                new Read(
                    r.getLong(1),
                    r.getTimestamp(3).toInstant().getEpochSecond(),
                    r.getString(4),
                    r.getObject(5, Integer.class))))
        .list()
        .forEach(e -> reads.putIfAbsent(e.getKey(), e.getValue()));
    var slots = new ArrayList<Slot>();
    long requiredAfter = schedule.requiredAfter(symbol);
    int eligible = 0;
    for (long t = from + 300; t <= end; t += 300) {
      Read r = reads.get(t);
      String state =
          r == null && t <= requiredAfter
              ? "NOT_SCHEDULED"
              : r == null && t == end
                  ? "PENDING"
                  : !bars.containsKey(t - 300)
                      ? "NO_BAR"
                      : r == null
                          ? "NO_READ"
                          : r.decided() < t
                                  || r.decided() >= t + 300
                                  || "LATE_CLOSE".equals(r.gate())
                              ? "LATE"
                              : "RECORDED";
      slots.add(
          new Slot(
              t,
              state,
              r == null ? null : r.gate(),
              r == null ? null : r.id(),
              r == null ? null : r.decided(),
              r == null ? null : r.ai()));
      if (r != null && recoverable(r.gate()) && state.equals("RECORDED")) eligible++;
    }
    var positions =
        db.sql(
                """
                SELECT opened_at,closed_at FROM trade WHERE user_id=? AND symbol=? AND venue=? AND opened_at IS NOT NULL
                AND opened_at<=? AND (closed_at IS NULL OR closed_at>=?)
                """)
            .params(user, symbol, venue.name(), stamp(now), stamp(from))
            .query((r, i) ->
                new Position(
                    r.getTimestamp(1).toInstant().getEpochSecond(),
                    r.getTimestamp(2) == null
                        ? null
                        : r.getTimestamp(2).toInstant().getEpochSecond()))
            .list();
    var trials = new ArrayList<Trial>();
    int exposed = 0;
    var snapshots =
        new ArrayList<>(
            db.sql(
                    """
                    SELECT f.entry_at,a.skip_reason,f.snapshot->>'regime',f.snapshot->>'ai',f.snapshot->>'target',
                    f.snapshot->>'atr',f.snapshot->>'friction',a.id
                    FROM forward_evidence f JOIN analysis_run a ON a.id=f.decision_id AND a.symbol=f.symbol
                    AND a.timeframe='5m' AND a.candle_open_time=f.entry_at-interval '10 minutes'
                    AND a.decided_at<=f.captured_at
                    WHERE f.symbol=? AND f.entry_at>? AND f.entry_at<=? AND f.captured_at<=?
                    AND f.snapshot->>'version'='1' AND (f.snapshot->>'entry')::bigint=extract(epoch from f.entry_at)
                    AND f.snapshot->>'decision'='SKIPPED'
                    ORDER BY f.entry_at DESC
                    """)
                .params(symbol, stamp(from + 300), stamp(end + 300), stamp(now))
                .query((r, i) ->
                    Map.entry(
                        r.getLong(8),
                        new Watch(
                            r.getLong(8),
                            r.getTimestamp(1).toInstant().getEpochSecond() - 300,
                            r.getString(2),
                            r.getString(3),
                            r.getInt(4),
                            r.getDouble(5),
                            r.getDouble(6),
                            r.getString(7) == null ? -1 : r.getDouble(7))))
                .list());
    // Fired plans have their own timestamps. Freeze the existing plan, never infer its side
    // from the subsequent move. Start observing at the first grid close after the veto.
    var blocked =
        db.sql(
                """
                SELECT a.id,date_bin('5 minutes',a.decided_at,timestamptz '2000-01-01 UTC')+interval '5 minutes',
                a.skip_reason,coalesce(a.regime,'UNKNOWN'),r.direction,abs(r.target1_price-r.trigger_price),r.atr
                FROM ready_trade r JOIN analysis_run a ON a.id=r.fired_decision_id AND r.symbol=a.symbol
                WHERE a.symbol=? AND a.decided_at>=? AND a.decided_at<? AND r.created_at<=a.decided_at AND r.re_entry_of_trade IS NULL
                AND a.skip_reason IN ('ORDER_FLOW_AGAINST','LOW_REWARD_TO_RISK')
                ORDER BY a.decided_at DESC,a.id DESC
                """)
            .params(symbol, stamp(from), stamp(end))
            .query((r, i) ->
                Map.entry(
                    r.getLong(1),
                    new Watch(
                        r.getLong(1),
                        r.getTimestamp(2).toInstant().getEpochSecond(),
                        "PLAN_" + r.getString(3),
                        r.getString(4),
                        "LONG".equals(r.getString(5)) ? 1 : -1,
                        r.getDouble(6),
                        r.getDouble(7),
                        0)))
            .list();
    eligible += blocked.size();
    snapshots.addAll(blocked);
    snapshots.sort(Comparator.comparingLong(e -> -e.getValue().source()));
    for (var e : snapshots) {
      Watch w = e.getValue();
      Read r = reads.get(w.source());
      if (w.gate() == null) continue;
      boolean plan = w.gate().startsWith("PLAN_");
      if ((!plan
              && (r == null
                  || r.id() != e.getKey()
                  || !recoverable(w.gate())
                  || r.decided() < w.source()))
          || !bars.containsKey(w.source() - 300)
          || w.atr() <= 0
          || w.target() <= 0
          || w.friction() < 0) continue;
      var path =
          List.copyOf(bars.subMap(w.source() - 900, true, w.source() + 4200, false).values());
      var trial = RecoveryReplay.replay(w, path, ForwardModel.costs(symbol));
      long until = trial.entry() != null ? trial.entry() : Math.min(end, w.source() + 1500);
      if (positions.stream()
          .anyMatch(p ->
              p.start() <= until && (p.end() == null || p.end() > w.source() - (plan ? 300 : 0)))) {
        exposed++;
        continue;
      }
      if (path.size() < Math.min(17, 3 + (end - w.source()) / 300))
        trial = new Trial(w, path, "GAP", 0, 0, null, null, null, null, null, null);
      trials.add(trial);
    }
    return new Report(
        symbol,
        now,
        end + 300,
        slots,
        trials,
        fills(user, symbol, from, now, venue),
        eligible,
        eligible - exposed - trials.size(),
        exposed);
  }

  private static boolean recoverable(String reason) {
    return reason != null
        && switch (reason) {
          case "NO_SETUP", "NO_CODE_SETUP", "ORDER_FLOW_AGAINST", "LOW_REWARD_TO_RISK" -> true;
          default -> false;
        };
  }

  private List<Fill> fills(UUID user, String symbol, long from, long now, ExchangeVenue venue) {
    return db.sql(
            """
            SELECT t.id,t.venue,coalesce(s.strategy_candidate,s.setup_type,'UNKNOWN'),coalesce(a.regime,'UNKNOWN'),
            coalesce(s.trading_style,'UNASSIGNED'),t.direction,t.opened_at,t.closed_at,
            extract(epoch from t.opened_at-a.decided_at),t.pnl,t.fees,t.exit_reason,
            CASE WHEN t.direction='LONG' THEN x.hi-s.entry_price ELSE s.entry_price-x.lo END::float8,
            CASE WHEN t.direction='LONG' THEN s.entry_price-x.lo ELSE x.hi-s.entry_price END::float8,
            CASE WHEN t.direction='LONG' THEN t.exit_price-t.entry_price ELSE t.entry_price-t.exit_price END::float8,
            ((CASE WHEN t.direction='LONG' THEN 1 ELSE -1 END)*
             (t.entry_price-CASE WHEN t.venue='LIVE' THEN 0 ELSE t.price_shift END-s.entry_price))::float8,
            (SELECT ((CASE WHEN t.direction='LONG' THEN 1 ELSE -1 END)*(z.close-y.open))::float8
             FROM candle y JOIN candle z ON z.symbol=y.symbol AND z.timeframe=y.timeframe
             AND z.open_time=y.open_time+interval '10 minutes'
             WHERE y.symbol=t.symbol AND y.timeframe='5m'
             AND y.open_time=to_timestamp(ceil(extract(epoch from t.closed_at)/300)*300)
             AND z.open_time+interval '5 minutes'<=?
             AND EXISTS(SELECT FROM candle m WHERE m.symbol=y.symbol AND m.timeframe=y.timeframe AND m.open_time=y.open_time+interval '5 minutes'))
            FROM trade t JOIN analysis_run a ON a.id=t.decision_id AND a.symbol=t.symbol
            LEFT JOIN signal s ON s.analysis_run_id=a.id
            LEFT JOIN LATERAL (
            SELECT max(high) hi,min(low) lo FROM candle c WHERE c.symbol=t.symbol AND c.timeframe='5m'
            AND c.open_time>=t.opened_at AND c.open_time+interval '5 minutes'<=t.closed_at
            AND c.open_time<t.closed_at
            HAVING count(*)>0 AND count(*)=floor(extract(epoch from t.closed_at)/300)-ceil(extract(epoch from t.opened_at)/300)
            ) x ON true
            WHERE t.user_id=? AND t.symbol=? AND t.venue=? AND t.status='CLOSED' AND t.pnl IS NOT NULL
            AND t.opened_at>=a.decided_at AND t.closed_at>=t.opened_at AND t.closed_at>=? AND t.closed_at<=?
            ORDER BY t.closed_at,t.id
            """)
        .params(stamp(now), user, symbol, venue.name(), stamp(from), stamp(now))
        .query((r, i) ->
            new Fill(
                r.getLong(1),
                r.getString(2),
                r.getString(3),
                r.getString(4),
                r.getString(5),
                r.getString(6),
                r.getTimestamp(7).toInstant().getEpochSecond(),
                r.getTimestamp(8).toInstant().getEpochSecond(),
                r.getDouble(9),
                r.getDouble(10),
                r.getDouble(11),
                r.getString(12),
                r.getObject(13, Double.class),
                r.getObject(14, Double.class),
                r.getObject(15, Double.class),
                r.getObject(16, Double.class),
                r.getObject(17, Double.class)))
        .list();
  }
}
