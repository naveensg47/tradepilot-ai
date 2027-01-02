package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.backtest.tradefilm.FilmStep;
import ai.tradepilot.backtest.tradefilm.FilmStep.Kind;
import ai.tradepilot.backtest.tradefilm.FilmedTrade;
import ai.tradepilot.backtest.tradefilm.TradeFilmSource;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

/** What the trade film reads from PostgreSQL (ADR-0206): plan, looks, steps, review and reads. */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(PostgresTestContainer.class)
class TradeFilmIT {

  private static final long DECISION = 983601;

  @Autowired private JdbcTemplate jdbc;
  @Autowired private TradeFilmSource source;

  @Test
  void readsEverythingThatWasThoughtAndDone() {
    UUID user = user();
    long id = openTrade(user, DECISION, "BREAKOUT", "v16");
    jdbc.update("UPDATE trade SET status = 'CLOSED', closed_at = now() WHERE id = ?", id);
    jdbc.update(
        "INSERT INTO ready_trade (symbol, source_decision_id, direction, setup_type, conviction,"
            + " trigger_price, stop_price, target1_price, target2_price, target3_price, atr,"
            + " price_at_arming, reason, created_at, expires_at, status, closed_at,"
            + " fired_decision_id) VALUES ('XAUTUSD', ?, 'LONG', 'BREAKOUT', 3, 3600, 3594, 3610,"
            + " 3615, 3620, 2, 3598, 'Support holds', now() - interval '9 minutes',"
            + " now() + interval '1 hour', 'FIRED', now(), ?)",
        DECISION,
        DECISION);
    jdbc.update(
        "INSERT INTO trade_event (trade_id, event_type, detail, at) VALUES (?, 'FILLED', 'x',"
            + " now())",
        id);
    jdbc.update(
        "INSERT INTO trade_review (trade_id, reviewed_at, by_ai, cause, went_right, went_wrong,"
            + " lesson, facts, prompt_version) VALUES (?, now(), true, 'NORMAL_LOSS', 'a', 'b',"
            + " 'Wait', 'f', 'v')",
        id);
    jdbc.update(
        "UPDATE analysis_run SET ai_model = 'm', ai_judgement ="
            + " '{\"trade\": true, \"direction\": \"LONG\", \"reasoning\": \"Buyers lead\"}'"
            + " WHERE id = ?",
        DECISION);

    FilmedTrade trade = source.trade(user, id).orElseThrow();
    assertThat(source.trade(UUID.randomUUID(), id)).as("another account").isEmpty();
    assertThat(trade.priceShift()).isEqualByComparingTo("5");
    assertThat(trade.planId()).isNotNull();
    assertThat(source.steps(trade))
        .extracting(FilmStep::kind)
        .containsExactlyInAnyOrder(Kind.PLAN, Kind.TRADE, Kind.REVIEW);
    Instant now = Instant.now();
    assertThat(source.reads("XAUTUSD", now.minus(Duration.ofMinutes(5)), now.plusSeconds(60)))
        .anySatisfy(read -> {
          assertThat(read.code()).isEqualTo("LONG");
          assertThat(read.text()).isEqualTo("Buyers lead");
        });
  }

  private UUID user() {
    UUID user = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO app_user (id, email, password_hash, role, status, created_at)"
            + " VALUES (?, ?, 'x', 'USER', 'ACTIVE', now())",
        user,
        user + "@example.com");
    return user;
  }

  /** A running gold buy on the testnet, whose prices are 5 points above the real market. */
  private long openTrade(UUID user, long decision, String setup, String promptVersion) {
    jdbc.update(
        "INSERT INTO analysis_run (id, symbol, timeframe, candle_open_time, decided_at,"
            + " close_price, outcome, skip_reason, prompt_version) VALUES (?, 'XAUTUSD', '5m',"
            + " now() - ? * interval '1 hour', now(), 3600, 'SKIPPED', 'TEST', ?)",
        decision,
        decision % 1000,
        promptVersion);
    jdbc.update(
        "INSERT INTO signal (analysis_run_id, symbol, timeframe, direction, setup_type,"
            + " conviction, entry_price, stop_price, target1_price, target2_price, target3_price,"
            + " risk_per_unit, reward_to_risk, size_contracts, risk_amount, notional, leverage,"
            + " capped_by_leverage, reference_equity, status, created_at) VALUES (?, 'XAUTUSD',"
            + " '5m', 'LONG', ?, 4, 3600, 3594, 3610, 3615, 3620, 6, 2, 5, 1, 1, 1, false, 100,"
            + " 'NEW', now())",
        decision,
        setup);
    Long check =
        jdbc.queryForObject(
            "INSERT INTO pre_trade_check (decision_id, user_id, allowed, state, vetoes,"
                + " allowed_risk_pct, checked_at, trading_mode) VALUES (?, ?, true, 'ACTIVE', '[]',"
                + " 0.5, now(), 'EXCHANGE') RETURNING id",
            Long.class,
            decision,
            user);
    return jdbc.queryForObject(
        "INSERT INTO trade (pre_trade_check_id, decision_id, user_id, symbol, direction, status,"
            + " client_order_id, contracts, filled_contracts, planned_entry, stop_price,"
            + " take_profit_price, entry_price, price_shift, risk_pct, entry_expires_at,"
            + " created_at, updated_at, opened_at, risk_amount, equity_at_entry)"
            + " VALUES (?, ?, ?, 'XAUTUSD', 'LONG', 'OPEN', ?, 5, 5, 3605, 3599, 3625, 3605, 5,"
            + " 0.5, now(), now(), now(), now() - interval '1 minute', 5, 200) RETURNING id",
        Long.class,
        check,
        decision,
        user,
        "opinion-" + check);
  }
}
