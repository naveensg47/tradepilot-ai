package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.backtest.forward.ForwardCollector;
import ai.tradepilot.backtest.forward.ForwardReports;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.exchange.ExchangeVenue;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Testcontainers;

@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(PostgresTestContainer.class)
@Transactional
class ForwardEvidenceIT {
  @Autowired JdbcClient db;
  @Autowired ForwardCollector collector;
  @Autowired ForwardReports reports;

  @Autowired private ai.tradepilot.backtest.forward.DecisionAudit audit;

  @Test
  void priceBreakRequiresAFrozenDirectSkipAndCompletePath() {
    Instant close = Timeframe.M5.floor(Instant.now()).minusSeconds(7200);
    db.sql(
            """
            INSERT INTO candle(symbol,timeframe,open_time,open,high,low,close,volume)
            SELECT 'XAUTUSD','5m',?::timestamptz+i*interval '5 minutes',
            CASE WHEN i<0 THEN 2999 ELSE 3002 END,CASE WHEN i<0 THEN 3000 ELSE 3004 END,
            CASE WHEN i<0 THEN 2998 ELSE 3001 END,CASE WHEN i<0 THEN 2999 ELSE 3003 END,1
            FROM generate_series(-3,13) i
            """)
        .param(Timestamp.from(close))
        .update();
    db.sql(
            """
            WITH a AS (INSERT INTO analysis_run(symbol,timeframe,candle_open_time,decided_at,close_price,outcome,skip_reason)
            VALUES('XAUTUSD','5m',?::timestamptz-interval '5 minutes',?,2999,'SKIPPED','NO_SETUP') RETURNING id,decided_at)
            INSERT INTO forward_evidence(symbol,entry_at,captured_at,decision_id,snapshot)
            SELECT 'XAUTUSD',decided_at+interval '5 minutes',decided_at,id,
            jsonb_build_object('version',1,'decision','SKIPPED','entry',?::bigint,'target',10,'atr',4,'friction',1,'regime','RANGING','ai',0) FROM a
            """)
        .params(Timestamp.from(close), Timestamp.from(close), close.getEpochSecond() + 300)
        .update();
    // A faster strategy decision shares the second but never the exact market close.
    db.sql(
            "INSERT INTO analysis_run(symbol,timeframe,candle_open_time,decided_at,close_price,outcome,skip_reason) VALUES('XAUTUSD','5m',?::timestamptz-interval '5 minutes'+interval '1 millisecond',?,2999,'SKIPPED','ON_TRIAL')")
        .params(Timestamp.from(close), Timestamp.from(close.minusSeconds(1)))
        .update();
    var report = audit.report(UUID.randomUUID(), "XAUTUSD", 7, ExchangeVenue.TESTNET);
    assertThat(report.eligible()).isOne();
    assertThat(report.trials()).hasSize(1);
    var json = new tools.jackson.databind.json.JsonMapper().valueToTree(report);
    assertThat(json.at("/trials/0/state").asString()).isEqualTo("SCORED");
    assertThat(json.at("/trials/0/entry").asLong()).isEqualTo(close.getEpochSecond() + 600);
    db.sql(
            """
            WITH veto AS (
              INSERT INTO analysis_run(symbol,timeframe,candle_open_time,decided_at,close_price,outcome,skip_reason)
              VALUES('XAUTUSD','5m',?::timestamptz-interval '7 minutes',?::timestamptz-interval '2 minutes',2999,'SKIPPED','ORDER_FLOW_AGAINST')
              RETURNING id,decided_at)
            INSERT INTO ready_trade(symbol,source_decision_id,direction,setup_type,conviction,trigger_price,
              stop_price,target1_price,target2_price,target3_price,atr,price_at_arming,reason,created_at,expires_at,status,closed_at,fired_decision_id)
            SELECT 'XAUTUSD',id,'SHORT','BREAKOUT',3,3000,3004,2990,2980,2970,4,3001,'fixture',decided_at-interval '10 minutes',
              decided_at+interval '1 hour','FIRED',decided_at,id FROM veto
            """)
        .params(Timestamp.from(close), Timestamp.from(close))
        .update();
    var withPlan = audit.report(UUID.randomUUID(), "XAUTUSD", 7, ExchangeVenue.TESTNET);
    assertThat(withPlan.slots()).filteredOn(slot -> slot.id() != null).hasSize(1);
    assertThat(withPlan.trials()).hasSize(2);
    var plan = new tools.jackson.databind.json.JsonMapper().valueToTree(withPlan).at("/trials/1");
    assertThat(plan.at("/watch/gate").asString()).isEqualTo("PLAN_ORDER_FLOW_AGAINST");
    assertThat(plan.at("/watch/prior").asInt()).isEqualTo(-1);
    assertThat(plan.at("/side").asInt()).isOne();
    db.sql("DELETE FROM candle WHERE symbol='XAUTUSD' AND open_time=?")
        .param(Timestamp.from(close.plusSeconds(3000)))
        .update();
    assertThat(
            new tools.jackson.databind.json.JsonMapper()
                .valueToTree(audit.report(UUID.randomUUID(), "XAUTUSD", 7, ExchangeVenue.TESTNET))
                .at("/trials/0/state")
                .asString())
        .isEqualTo("GAP");
  }

  @Test
  void captureIsUniqueAndNeverBackfills() {
    Instant closed = Timeframe.M5.floor(Instant.now());
    db.sql(
            """
            INSERT INTO candle(symbol,timeframe,open_time,open,high,low,close,volume)
            SELECT 'TESTF','5m',?::timestamptz-i*interval '5 minutes',100,102,98,101,1 FROM generate_series(1,320) i
            """)
        .param(Timestamp.from(closed))
        .update();
    collector.capture("TESTF", closed.minusSeconds(60));
    collector.capture("TESTF", closed.plusSeconds(240));
    collector.capture("TESTF", closed.plusSeconds(240));
    var report = reports.report(UUID.randomUUID(), "TESTF", 7);
    assertThat(report.groups().getFirst().pending()).isEqualTo(1);
    assertThat(report.health().noSource()).isOne();
    assertThat(report.health().lastBarClose()).isEqualTo(closed.getEpochSecond());
    assertThat(report.health().maturing()).isOne();
    assertThat(report.groups().getFirst().paired()).isZero();
  }

  @Test
  void freezesTheSourceVerdictAndIgnoresLaterEdits() {
    Instant closed = Timeframe.M5.floor(Instant.now());
    db.sql(
            """
            INSERT INTO candle(symbol,timeframe,open_time,open,high,low,close,volume)
            SELECT 'TESTV','5m',?::timestamptz-i*interval '5 minutes',100,102,CASE WHEN i=1 THEN 95 ELSE 98 END,101,1 FROM generate_series(1,288) i
            """)
        .param(Timestamp.from(closed))
        .update();
    db.sql(
            """
            INSERT INTO analysis_run(symbol,timeframe,candle_open_time,decided_at,close_price,outcome,ai_judgement)
            VALUES('TESTV','5m',?,?,101,'SIGNAL','{"trade":true,"conviction":4,"direction":"LONG","plan":{"stop":95,"target1":110}}')
            """)
        .params(Timestamp.from(closed.minusSeconds(300)), Timestamp.from(closed))
        .update();
    db.sql("UPDATE analysis_run SET regime='RANGING' WHERE symbol='TESTV'").update();
    db.sql(
            """
            WITH slots AS (SELECT ?::timestamptz cutoff)
            INSERT INTO forward_evidence(symbol,entry_at,captured_at,snapshot,outcome,resolved_at)
            SELECT 'TESTV',cutoff-i*interval '1 day',cutoff-i*interval '1 day'-interval '1 minute',
            '{"version":1,"regime":"RANGING","sweep":1}'::jsonb,
            '{"gap":false,"technical":{"stressed":2}}'::jsonb,
            cutoff+CASE WHEN i=10 THEN interval '1 day' ELSE interval '-1 day' END
            FROM slots,generate_series(10,11) i
            """)
        .param(Timestamp.from(closed))
        .update();
    collector.capture("TESTV", closed.plusSeconds(30));
    db.sql("UPDATE analysis_run SET ai_judgement=NULL WHERE symbol='TESTV'").update();
    collector.capture("TESTV", closed.plusSeconds(60));
    var f = reports.report(UUID.randomUUID(), "TESTV", 7).recent().getFirst().forecast();
    assertThat(
            db.sql(
                    "SELECT selection->'ranked'->0->>'samples' FROM forward_evidence WHERE symbol='TESTV' AND selection IS NOT NULL")
                .query(String.class)
                .single())
        .isEqualTo("1");
    assertThat(f.ai()).isEqualTo(1);
    assertThat(f.conviction()).isEqualTo(4);
    assertThat(reports.report(UUID.randomUUID(), "TESTV", 7).health().lastVerdict()).isNotNull();
    assertThat(f.sweep()).isEqualTo(1);
    assertThat(f.advice().stop()).isEqualTo(95);
  }

  @Test
  void resolvesOnceAndScopesPaperOutcomes() {
    UUID owner = UUID.randomUUID();
    db.sql(
            "INSERT INTO app_user (id,email,password_hash,role,status,created_at) VALUES (?,?,'x','USER','ACTIVE',now())")
        .params(owner, owner + "@example.com")
        .update();
    Instant entry = Timeframe.M5.floor(Instant.now()).minusSeconds(5400);
    long id =
        db.sql(
                """
                INSERT INTO analysis_run(symbol,timeframe,candle_open_time,decided_at,close_price,outcome)
                VALUES('FWIT','5m',?::timestamptz-interval '10 minutes',now(),100,'SIGNAL') RETURNING id
                """)
            .param(Timestamp.from(entry))
            .query(Long.class)
            .single();
    db.sql(
            """
            INSERT INTO signal(analysis_run_id,symbol,timeframe,direction,setup_type,conviction,entry_price,stop_price,target1_price,target2_price,target3_price,risk_per_unit,reward_to_risk,size_contracts,risk_amount,notional,leverage,capped_by_leverage,reference_equity,status,created_at,activated_at,closed_at,exit_price,result_r)
            VALUES(?,'FWIT','5m','LONG','RETEST',3,100,90,110,120,130,10,3,1,10,100,1,false,1000,'TIMED_OUT',now(),now(),now(),105,0.5)
            """)
        .param(id)
        .update();
    db.sql(
            "INSERT INTO pre_trade_check(decision_id,user_id,allowed,state,vetoes,allowed_risk_pct,checked_at) VALUES(?,?,true,'OK','[]',0.5,now())")
        .params(id, owner)
        .update();
    db.sql(
            """
            INSERT INTO forward_evidence(symbol,entry_at,captured_at,decision_id,snapshot)
            VALUES ('FWIT',?, ?, ?,jsonb_build_object('version',1,'entry',?::bigint,'session','OTHER','regime','RANGING','ai',0,'sweep',1,'breakout',0,'watch',0,'high',102,'low',98,'edge',98,'fragile',false,'friction',1,'target',10,'atr',2))
            """)
        .params(
            Timestamp.from(entry),
            Timestamp.from(entry.minusSeconds(60)),
            id,
            entry.getEpochSecond())
        .update();
    db.sql(
            """
            INSERT INTO candle(symbol,timeframe,open_time,open,high,low,close,volume)
            SELECT 'FWIT','5m',?::timestamptz+i*interval '5 minutes',100,102,98,101,1 FROM generate_series(-1,11) i
            """)
        .param(Timestamp.from(entry))
        .update();
    collector.resolve("FWIT", Instant.now());
    collector.resolve("FWIT", Instant.now());
    var report = reports.report(owner, "FWIT", 7);
    assertThat(report.groups().getFirst().paired()).isEqualTo(1);
    assertThat(report.recent().getFirst().outcome().ai().side()).isZero();
    assertThat(report.account().closed()).isEqualTo(1);
    assertThat(report.rolling().recentResolved()).isOne();
    assertThat(report.timing()).hasSize(1);
    assertThat(report.timing().getFirst().decisionFill()).isZero();
    assertThat(report.timing().getFirst().paperClosed()).isOne();
    assertThat(reports.report(UUID.randomUUID(), "FWIT", 7).timing()).isEmpty();
    db.sql("UPDATE signal SET closed_at=activated_at-interval '1 second' WHERE analysis_run_id=?")
        .param(id)
        .update();
    assertThat(reports.report(owner, "FWIT", 7).timing().getFirst().paperClosed()).isZero();
    assertThat(report.shadow().legacy()).isOne();
    assertThat(report.shadow().paper().eligible()).isZero();
    db.sql(
            "UPDATE forward_evidence SET selection=jsonb_build_object('version',1,'entry',snapshot->'entry','expires',snapshot->'entry','regime','RANGING','high',102,'low',98,'target',10,'ranked','[]'::jsonb,'choice','SWEEP','side',1) WHERE symbol='FWIT'")
        .update();
    db.sql("UPDATE signal SET activated_at=?,closed_at=? WHERE analysis_run_id=?")
        .params(Timestamp.from(entry), Timestamp.from(entry.plusSeconds(600)), id)
        .update();
    db.sql("UPDATE pre_trade_check SET checked_at=? WHERE decision_id=?")
        .params(Timestamp.from(entry), id)
        .update();
    var matched = reports.report(owner, "FWIT", 7).shadow().paper();
    assertThat(reports.report(owner, "FWIT", 7).adaptive().paper().matched()).isOne();
    assertThat(reports.report(UUID.randomUUID(), "FWIT", 7).adaptive().paper().matched()).isZero();
    assertThat(matched.matched()).isOne();
    assertThat(matched.filteredR()).isEqualTo(matched.baselineR());
    assertThat(reports.report(UUID.randomUUID(), "FWIT", 7).shadow().paper().eligible()).isZero();
    assertThat(report.paths()).hasSize(1);
    assertThat(report.paths().getFirst().allowed()).isOne();
    assertThat(reports.report(UUID.randomUUID(), "FWIT", 7).paths()).isEmpty();
    assertThat(report.account().netR()).isLessThan(report.account().paperR());
    assertThat(reports.report(UUID.randomUUID(), "FWIT", 7).account().accepted()).isZero();
  }

  @Test
  void reportsClosureSeparatelyFromUnlinkedAndOverdue() {
    var owner = UUID.randomUUID();
    var empty = reports.report(owner, "TESTH", 7).health();
    assertThat(empty.lastBarClose()).isNull();
    assertThat(empty.lastCapture()).isNull();
    db.sql(
"""
WITH t AS (SELECT date_bin('5 minutes',now(),timestamptz '2000-01-01 UTC')-interval '3 hours' e),
a AS (INSERT INTO analysis_run(symbol,timeframe,candle_open_time,decided_at,close_price,outcome,skip_reason)
SELECT 'TESTH','5m',e-interval '10 minutes',e-interval '5 minutes',100,'SKIPPED','MARKET_CLOSED' FROM t RETURNING id)
INSERT INTO forward_evidence(symbol,entry_at,captured_at,decision_id,snapshot)
SELECT 'TESTH',e,e-interval '1 minute',id,
jsonb_build_object('entry',extract(epoch from e)::bigint,'session','OTHER','regime','UNKNOWN','version',1,'sweep',0,'breakout',0,'watch',0,'high',102,'low',98,'edge',98,'fragile',false,'friction',1,'target',10,'atr',2) FROM t,a
""")
        .update();
    var health = reports.report(owner, "TESTH", 7).health();
    assertThat(health.lastVerdict()).isNull();
    assertThat(health.overdue()).isOne();
    assertThat(health.marketClosed()).isOne();
    assertThat(health.noSource()).isZero();
  }
}
