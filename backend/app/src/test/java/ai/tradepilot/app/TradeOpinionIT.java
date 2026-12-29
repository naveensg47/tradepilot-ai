package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.judge.AiCallInfo;
import ai.tradepilot.analysis.judge.AiSpendHistory;
import ai.tradepilot.analysis.tradeopinion.TradeOpinionNotes;
import ai.tradepilot.analysis.tradeopinion.TradeVerdict;
import ai.tradepilot.signal.tradeopinion.RuleTrade;
import ai.tradepilot.signal.tradeopinion.TradeOpinion;
import ai.tradepilot.signal.tradeopinion.TradeOpinionRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Opinions on rule trades (ADR-0175, Flyway V83) against PostgreSQL: only a running trade of a rule
 * that did not ask the AI gets one, a failed try is repeated later, a written one is final and its
 * tokens count in the AI budget.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(PostgresTestContainer.class)
class TradeOpinionIT {

  @Autowired private JdbcTemplate jdbc;
  @Autowired private TradeOpinionRepository opinions;
  @Autowired private AiSpendHistory spend;

  @Test
  void aRuleTradeGetsOneOpinion() {
    UUID user = user();
    long id = openTrade(user, 973601, "MULTI_DAY_BREAKOUT", null);
    Instant now = Instant.now();
    Instant since = now.minus(Duration.ofHours(1));
    long calls = spend.usedSince(now.minusSeconds(60)).calls();

    assertThat(opinions.waiting(user, 973601, since)).isTrue();
    assertThat(opinions.next(user, now, now)).as("entered too long ago").isEmpty();
    RuleTrade trade = opinions.next(user, since, now).orElseThrow();
    assertThat(trade.id()).isEqualTo(id);
    assertThat(trade.entry()).as("testnet price less its gap").isEqualByComparingTo("3600");
    assertThat(trade.target()).isEqualByComparingTo("3620");

    save(id, now, TradeOpinionNotes.unavailable("Daily AI budget used", null));
    assertThat(opinions.next(user, since, now.minusSeconds(300))).as("not at once").isEmpty();
    assertThat(opinions.next(user, since, now.plusSeconds(1))).isPresent();
    assertThat(opinions.waiting(user, 973601, since)).isTrue();

    AiCallInfo call = new AiCallInfo("claude-opus-5-5", 3000, 200, 10);
    save(id, now, new TradeOpinionNotes(TradeVerdict.DISAGREES, "a", "b", "c", call, null));
    save(id, now, TradeOpinionNotes.unavailable("late failure", null));
    assertThat(opinions.next(user, since, now.plusSeconds(1))).isEmpty();
    assertThat(opinions.waiting(user, 973601, since)).isFalse();
    TradeOpinionNotes stored = opinions.find(user, 973601).orElseThrow().notes();
    assertThat(stored.verdict()).isEqualTo(TradeVerdict.DISAGREES);
    assertThat(stored.watch()).isEqualTo("c");
    assertThat(opinions.find(UUID.randomUUID(), 973601)).isEmpty();
    assertThat(spend.usedSince(now.minusSeconds(60)).calls()).isEqualTo(calls + 1);
    assertThat(spend.usedSinceByModel(now.minusSeconds(60), "claude-opus-5-5").inputTokens())
        .isGreaterThanOrEqualTo(3000);
  }

  @Test
  void tradesTheAiMadeOrAgreedToAndClosedOnesGetNone() {
    UUID user = user();
    Instant now = Instant.now();
    Instant since = now.minus(Duration.ofHours(1));
    openTrade(user, 973602, "BREAKOUT", "v16");
    assertThat(opinions.next(user, since, now)).as("the AI's own trade").isEmpty();
    jdbc.update("UPDATE signal SET setup_type = 'RANGE_TRIAL' WHERE analysis_run_id = 973602");
    assertThat(opinions.next(user, since, now)).as("the AI was asked before").isEmpty();
    jdbc.update("UPDATE analysis_run SET prompt_version = NULL WHERE id = 973602");
    assertThat(opinions.next(user, since, now)).isPresent();
    jdbc.update("UPDATE trade SET status = 'CLOSED', closed_at = now() WHERE decision_id = 973602");
    assertThat(opinions.next(user, since, now)).as("already closed").isEmpty();
  }

  private void save(long id, Instant at, TradeOpinionNotes notes) {
    opinions.save(new TradeOpinion(id, at, notes), "facts", "trade-opinion-v1");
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
