package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

/**
 * Upgrading a V36 database (before Sprint 01 and ADR-0072) keeps every existing account, setting
 * and trade row, then the rest of the migrations apply cleanly. Runs on its own container, so it
 * starts from V36 rather than from the shared, fully migrated test database.
 */
@Testcontainers(disabledWithoutDocker = true)
class SprintMigrationIT {

  /** V36 to V41 preserves seeded rows and adds the good-day defaults; V42 onwards applies after. */
  @Test
  void upgradePreservesExistingAccountAndHistory() {
    try (var db = new PostgreSQLContainer(PostgresTestContainer.IMAGE)) {
      db.start();
      var ds = new DriverManagerDataSource(db.getJdbcUrl(), db.getUsername(), db.getPassword());
      var jdbc = JdbcClient.create(ds);
      Flyway.configure().dataSource(ds).target("36").load().migrate();
      assertThat(Flyway.configure().dataSource(ds).load().info().current().getVersion().toString())
          .isEqualTo("36");
      jdbc.sql(
              """
              INSERT INTO app_user(id,email,password_hash,role,status,created_at)
                VALUES ('00000000-0000-0000-0000-000000000001','fixture@example.invalid','fake','USER','ACTIVE',now());
              INSERT INTO discipline_profile(user_id,daily_loss_pct,max_trades_per_day,max_open_positions,loss_streak,cooldown_minutes,risk_pct,max_leverage,blackout_before_minutes,blackout_after_minutes,min_checklist_score,created_at,updated_at)
                SELECT id,5,8,2,3,15,0.75,2,10,10,75,now(),now() FROM app_user;
              INSERT INTO pending_setting_change(user_id,setting,old_value,new_value,requested_at,applies_at)
                SELECT id,'RISK_PCT',0.75,1,now(),now()+interval '1 day' FROM app_user;
              INSERT INTO exchange_api_key(user_id,api_key_cipher,api_secret_cipher,key_hint,created_at)
                SELECT id,'synthetic-key','synthetic-secret','test',now() FROM app_user;
              INSERT INTO discipline_event(user_id,event_type,occurred_at) SELECT id,'KILL',now() FROM app_user;
              INSERT INTO daily_review(review_date,zone,window_start,window_end,calls,wins,losses,net_points,lessons_by_ai,report,facts,ai_input_tokens,created_at)
                VALUES(current_date,'UTC',now()-interval '1 day',now(),2,1,1,9,true,'history','facts',321,now());
              INSERT INTO analysis_run(id,symbol,timeframe,candle_open_time,decided_at,close_price,outcome,skip_reason)
                VALUES(9001,'BTCUSD','1h',now(),now(),96000,'SKIPPED','TEST');
              INSERT INTO pre_trade_check(decision_id,user_id,allowed,state,vetoes,allowed_risk_pct,checked_at,trading_mode)
                SELECT 9001,id,true,'ACTIVE','[]',0.5,now(),'EXCHANGE' FROM app_user;
              INSERT INTO trade(pre_trade_check_id,decision_id,user_id,symbol,direction,status,client_order_id,contracts,filled_contracts,planned_entry,stop_price,take_profit_price,risk_pct,entry_expires_at,created_at,updated_at)
                SELECT id,9001,user_id,'BTCUSD','LONG','OPEN','fixture',5,5,96000,95000,99000,0.5,now(),now(),now() FROM pre_trade_check;
              """)
          .update();
      var before = snapshot(jdbc);
      var toV41 = Flyway.configure().dataSource(ds).target("41").load();
      assertThat(toV41.migrate().migrationsExecuted).isEqualTo(1);
      toV41.validate();
      assertThat(toV41.info().current().getVersion().toString()).isEqualTo("41");
      assertThat(snapshot(jdbc)).isEqualTo(before);
      assertThat(
              jdbc.sql("select good_day_pct=2 and good_day_stop=0 from discipline_profile")
                  .query(Boolean.class)
                  .single())
          .isTrue();
      // Later migrations (V42 one live trade per market, ADR-0075) apply on the upgraded data.
      Flyway latest = Flyway.configure().dataSource(ds).load();
      latest.migrate();
      latest.validate();
      assertThat(snapshot(jdbc)).isEqualTo(before);
      // V62 (ADR-0109): everything before the account switch ran on the testnet.
      assertThat(
              jdbc.sql(
                      "select (select venue from trade) = 'TESTNET'"
                          + " and (select venue from exchange_api_key) = 'TESTNET'")
                  .query(Boolean.class)
                  .single())
          .isTrue();
      // V43 (IR-02): an existing review keeps its text but its provenance is unknown, so it is
      // marked as taught by private inputs of no known owner and is no longer fed to the AI.
      assertThat(
              jdbc.sql("select owner_inputs and inputs_from is null from daily_review")
                  .query(Boolean.class)
                  .single())
          .isTrue();
    }
  }

  /** Every original column of one seeded row per table, as JSON (later added columns left out). */
  private List<String> snapshot(JdbcClient jdbc) {
    return List.of(
            "app_user",
            "discipline_profile",
            "pending_setting_change",
            "exchange_api_key",
            "discipline_event",
            "daily_review",
            "trade",
            "pre_trade_check",
            "analysis_run")
        .stream()
        .map(table ->
            jdbc.sql(
                    "SELECT (to_jsonb(t)-'good_day_pct'-'good_day_stop'-'owner_inputs'-'inputs_from'"
                        + "-'venue'-'drawdown_brake_pct'-'price_shift'-'results_share')::text"
                        + " FROM "
                        + table
                        + " t")
                .query(String.class)
                .single())
        .toList();
  }
}
