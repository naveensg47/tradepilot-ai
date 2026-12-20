package ai.tradepilot.backtest.forward;

import ai.tradepilot.backtest.forward.ForwardModel.Advice;
import ai.tradepilot.backtest.forward.ForwardModel.Outcome;
import ai.tradepilot.backtest.forward.ForwardModel.Read;
import ai.tradepilot.backtest.forward.ForwardModel.Snapshot;
import ai.tradepilot.backtest.research.regime.RegimeLabeller;
import ai.tradepilot.backtest.research.regime.RegimeLabels;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.CandleRepository;
import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/** Only writes the ADR 0102 observation ledger. Never starts a model or exchange request. */
@Service
public class ForwardCollector {
  private final JdbcClient db;
  private final CandleRepository candles;
  private final Clock clock;
  private final RegimeLabeller labeller;
  private final JsonMapper json;

  public ForwardCollector(
      JdbcClient db,
      CandleRepository candles,
      Clock clock,
      JsonMapper json,
      RegimeLabeller labeller) {
    this.labeller = labeller;
    this.db = db;
    this.candles = candles;
    this.clock = clock;
    this.json = json;
  }

  @Scheduled(fixedDelay = 30000, initialDelay = 30000)
  public void tick() {
    for (String symbol : List.of("XAUTUSD", "BTCUSD")) {
      try {
        capture(symbol, clock.instant());
      } catch (RuntimeException e) {
        warn(symbol, "capture", e);
      }
      try {
        resolve(symbol, clock.instant());
      } catch (RuntimeException e) {
        warn(symbol, "resolution", e);
      }
    }
  }

  private static void warn(String symbol, String stage, RuntimeException e) {
    LoggerFactory.getLogger(ForwardCollector.class)
        .warn("{} forward {} failed ({})", symbol, stage, e.getClass().getSimpleName());
  }

  public void capture(String symbol, Instant now) {
    Instant closed = Timeframe.M5.floor(now);
    Instant entry = closed.plusSeconds(300);
    if (db.sql("SELECT 1 FROM forward_evidence WHERE symbol=? AND entry_at=?")
        .params(symbol, Timestamp.from(entry))
        .query(Integer.class)
        .optional()
        .isPresent()) return;
    var read =
        db.sql(
                """
                SELECT id,
                CASE WHEN ai_judgement->'conviction' IN ('1'::jsonb,'2'::jsonb,'3'::jsonb,'4'::jsonb,'5'::jsonb)
                THEN (ai_judgement->>'conviction')::numeric::int END conviction,
                coalesce(regime,'UNKNOWN') regime,outcome,
                CASE WHEN ai_judgement->'trade'='false'::jsonb AND ai_judgement->>'direction' IS NULL THEN 0
                WHEN ai_judgement->'trade'='true'::jsonb THEN CASE ai_judgement->>'direction' WHEN 'LONG' THEN 1 WHEN 'SHORT' THEN -1 END END ai,
                ai_judgement->'plan'->>'stop' stop,ai_judgement->'plan'->>'target1' target
                FROM analysis_run a WHERE symbol=? AND timeframe='5m' AND candle_open_time=?
                AND close_price=(SELECT c.close FROM candle c WHERE c.symbol=a.symbol AND c.timeframe=a.timeframe AND c.open_time=a.candle_open_time) AND decided_at>=? AND decided_at<=? AND NOT EXISTS(SELECT 1 FROM ready_trade r WHERE r.fired_decision_id=a.id)
                ORDER BY decided_at,id LIMIT 1
                """)
            .params(
                symbol,
                Timestamp.from(closed.minusSeconds(300)),
                Timestamp.from(closed),
                Timestamp.from(now))
            .query((r, i) ->
                new Read(
                    r.getLong("id"),
                    r.getString("regime"),
                    r.getString("outcome"),
                    r.getObject("ai", Integer.class),
                    r.getDouble("stop") > 0 && r.getDouble("target") > 0
                        ? new Advice(r.getDouble("stop"), r.getDouble("target"), null, null, 0)
                        : null,
                    r.getObject("conviction", Integer.class)))
            .optional()
            .orElse(new Read(null, "UNKNOWN", "UNREAD", null, null));
    if (read.id() == null && now.isBefore(closed.plusSeconds(210))) return;
    var history = candles.findRange(symbol, Timeframe.M5, closed.minusSeconds(288 * 300), closed);
    int from = history.size();
    while (from > 0
        && history
            .get(from - 1)
            .openTime()
            .equals(closed.minusSeconds((history.size() - from + 1) * 300L))) from--;
    if (history.size() - from < 21) return;
    List<Candle> tail = history.subList(from, history.size());
    if ("UNKNOWN".equals(read.regime()) && tail.size() >= 100) {
      var labels = labeller.label(Timeframe.M5, tail);
      var state = RegimeLabels.regime(labels[labels.length - 1]);
      if (state != null)
        read =
            new Read(
                read.id(),
                state.name(),
                read.decision(),
                read.ai(),
                read.direct(),
                read.conviction());
    }
    var s = ForwardModel.predict(symbol, entry, tail, read, null);
    if (read.id() != null && s.sweep() != 0) {
      var advice =
          db.sql(
                  """
                  SELECT stop_price,target1_price,trigger_price,price_at_arming,expires_at
                  FROM ready_trade WHERE source_decision_id=? AND symbol=? AND direction=? AND created_at<=? AND expires_at>?
                  AND re_entry_of_trade IS NULL ORDER BY created_at,id LIMIT 1
                  """)
              .params(
                  read.id(),
                  symbol,
                  s.sweep() > 0 ? "LONG" : "SHORT",
                  Timestamp.from(now),
                  Timestamp.from(entry))
              .query((r, i) ->
                  new Advice(
                      r.getDouble(1),
                      r.getDouble(2),
                      r.getDouble(3),
                      r.getDouble(4),
                      r.getTimestamp(5).toInstant().getEpochSecond()))
              .optional();
      if (advice.isPresent()) s = ForwardModel.predict(symbol, entry, tail, read, advice.get());
    }
    db.sql(
            """
            INSERT INTO forward_evidence(symbol,entry_at,decision_id,snapshot,selection)
            SELECT ?,?,?,CAST(? AS jsonb),CAST(? AS jsonb) WHERE clock_timestamp()>=? AND clock_timestamp()<?
            ON CONFLICT DO NOTHING
            """)
        .params(
            symbol,
            Timestamp.from(entry),
            read.id(),
            json.writeValueAsString(s),
            json.writeValueAsString(ShadowSelection.capture(db, symbol, now, s)),
            Timestamp.from(closed),
            Timestamp.from(entry))
        .update();
  }

  public void resolve(String symbol, Instant now) {
    var pending =
        db.sql(
                """
                SELECT snapshot FROM forward_evidence WHERE symbol=? AND outcome IS NULL AND entry_at<=?
                ORDER BY entry_at LIMIT 24
                """)
            .params(symbol, Timestamp.from(now.minusSeconds(3600)))
            .query((r, i) -> json.readValue(r.getString(1), Snapshot.class))
            .list();
    for (var s : pending) {
      Instant entry = Instant.ofEpochSecond(s.entry());
      var path =
          candles.findRange(symbol, Timeframe.M5, entry.minusSeconds(300), entry.plusSeconds(3600));
      List<Snapshot> later = List.of();
      if (s.sweep() != 0 && Integer.valueOf(0).equals(s.ai())) {
        later =
            db.sql(
                    """
                    SELECT snapshot FROM forward_evidence WHERE symbol=? AND entry_at>? AND entry_at<=? ORDER BY entry_at
                    """)
                .params(symbol, Timestamp.from(entry), Timestamp.from(entry.plusSeconds(900)))
                .query((r, i) -> json.readValue(r.getString(1), Snapshot.class))
                .list();
      }
      Outcome outcome = ForwardModel.score(symbol, s, path, later);
      if (outcome.gap() && now.isBefore(entry.plusSeconds(7200))) continue;
      db.sql(
              "UPDATE forward_evidence SET outcome=CAST(? AS jsonb),resolved_at=clock_timestamp() WHERE symbol=? AND entry_at=? AND outcome IS NULL")
          .params(json.writeValueAsString(outcome), symbol, Timestamp.from(entry))
          .update();
    }
  }
}
