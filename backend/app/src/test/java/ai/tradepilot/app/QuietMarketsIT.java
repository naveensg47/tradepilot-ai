package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.execution.manager.ExitPlan;
import ai.tradepilot.execution.manager.ManagementStage;
import ai.tradepilot.execution.manager.TradeManagement;
import ai.tradepilot.execution.manager.TradeManagementRepository;
import ai.tradepilot.risk.quiet.HolidayMode;
import ai.tradepilot.risk.quiet.QuietMarketRepository;
import ai.tradepilot.risk.quiet.QuietMarketSettings;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.junit.jupiter.Testcontainers;

/** Integration test: Flyway V69, the quiet-market switches and a scalp stored as a swing. */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(PostgresTestContainer.class)
class QuietMarketsIT {

  private static final Instant AT = Instant.parse("2026-12-18T20:00:00Z");

  @Autowired private QuietMarketRepository switches;
  @Autowired private TradeManagementRepository plans;
  @Autowired private JdbcClient jdbc;

  /** Leaves the database as other tests expect it. */
  @AfterEach
  void cleanUp() {
    jdbc.sql(
            "DELETE FROM trade_management WHERE trade_id IN (SELECT id FROM trade WHERE symbol ="
                + " 'QUIETUSD')")
        .update();
    jdbc.sql("DELETE FROM trade WHERE symbol = 'QUIETUSD'").update();
    jdbc.sql(
            "DELETE FROM pre_trade_check WHERE decision_id IN (SELECT id FROM analysis_run WHERE"
                + " symbol = 'QUIETUSD')")
        .update();
    jdbc.sql("DELETE FROM app_user WHERE email LIKE '%@quiet.example.com'").update();
    jdbc.sql("DELETE FROM analysis_run WHERE symbol = 'QUIETUSD'").update();
    jdbc.sql("DELETE FROM quiet_market").update();
  }

  @Test
  void keepsOneRowOfSwitches() {
    switches.save(new QuietMarketSettings(HolidayMode.PAUSE, false, true), AT);
    QuietMarketSettings last = new QuietMarketSettings(HolidayMode.HALF_SIZE, true, false);
    switches.save(last, AT.plusSeconds(60));

    assertThat(switches.find()).contains(last);
    assertThat(jdbc.sql("SELECT count(*) FROM quiet_market").query(Long.class).single())
        .isEqualTo(1);
  }

  @Test
  void aScalpThatBecomesASwingIsReadBackAsOne() {
    TradeManagement scalp =
        new TradeManagement(
            trade(),
            Timeframe.M5,
            new BigDecimal("4010"),
            new BigDecimal("4020"),
            new BigDecimal("4"),
            ExitPlan.STANDARD,
            ManagementStage.BREAK_EVEN,
            new BigDecimal("4001.6"),
            2,
            new BigDecimal("4020"),
            6,
            AT,
            AT,
            null,
            null,
            null,
            null,
            null,
            0,
            AT);
    plans.save(scalp);
    assertThat(plans.find(scalp.tradeId()).orElseThrow().runner()).isFalse();

    plans.save(scalp.asRunner(Timeframe.H1, new BigDecimal("15"), new BigDecimal("4110"), AT));

    TradeManagement stored = plans.find(scalp.tradeId()).orElseThrow();
    assertThat(stored.runnerSince()).isEqualTo(AT);
    assertThat(stored.runnerTarget()).isEqualByComparingTo("4110");
    assertThat(stored.timeframe()).isEqualTo(Timeframe.H1);
    assertThat(stored.atr()).isEqualByComparingTo("15");
    assertThat(stored.stage()).isEqualTo(ManagementStage.SECURED);
  }

  /** An ended trade with the rows it needs, so no background job acts on it. */
  private long trade() {
    UUID user = UUID.randomUUID();
    jdbc.sql(
            "INSERT INTO app_user (id, email, password_hash, role, status, created_at)"
                + " VALUES (:id, :email, 'x', 'USER', 'ACTIVE', now())")
        .param("id", user)
        .param("email", user + "@quiet.example.com")
        .update();
    long decision =
        jdbc.sql(
                "INSERT INTO analysis_run (symbol, timeframe, candle_open_time, decided_at,"
                    + " close_price, outcome) VALUES ('QUIETUSD', '5m', :at, :at, 4000, 'SIGNAL')"
                    + " RETURNING id")
            .param("at", AT.atOffset(ZoneOffset.UTC))
            .query(Long.class)
            .single();
    long check =
        jdbc.sql(
                "INSERT INTO pre_trade_check (decision_id, user_id, allowed, state, vetoes,"
                    + " allowed_risk_pct, checked_at, trading_mode) VALUES (:d, :u, TRUE,"
                    + " 'ACTIVE', '[]'::jsonb, 1, now(), 'EXCHANGE') RETURNING id")
            .param("d", decision)
            .param("u", user)
            .query(Long.class)
            .single();
    return jdbc.sql(
            "INSERT INTO trade (pre_trade_check_id, decision_id, user_id, symbol, direction,"
                + " status, client_order_id, contracts, filled_contracts, planned_entry,"
                + " stop_price, take_profit_price, risk_pct, entry_expires_at, created_at,"
                + " updated_at, opened_at, closed_at, exit_reason) VALUES (:c, :d, :u, 'QUIETUSD',"
                + " 'LONG', 'CLOSED', :cid, 8, 8, 4000, 3990, 4030, 1, now(), now(), now(), now(),"
                + " now(), 'WEEKEND_CLOSE') RETURNING id")
        .param("c", check)
        .param("d", decision)
        .param("u", user)
        .param("cid", "tp-quiet-" + check)
        .query(Long.class)
        .single();
  }
}
