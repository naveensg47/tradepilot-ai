package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.execution.autopilot.TradingMode;
import ai.tradepilot.execution.precheck.PreTradeCheck;
import ai.tradepilot.execution.precheck.PreTradeCheckRepository;
import ai.tradepilot.risk.discipline.DisciplineState;
import ai.tradepilot.risk.discipline.Veto;
import ai.tradepilot.risk.discipline.VetoCode;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Why an idea was not traded (ADR-0020, amendment 2), against PostgreSQL: the checks are found by
 * decision, with every rule that stopped them, and only the account's own. Everything is rolled
 * back, because the tests share one database.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(PostgresTestContainer.class)
@Transactional
class ChecksByDecisionIT {

  private static final String SYMBOL = "WHYUSD";

  @Autowired private JdbcTemplate jdbc;
  @Autowired private PreTradeCheckRepository checks;

  @Test
  void findsTheAccountsOwnChecksWithEveryReason() {
    UUID user = user();
    UUID other = user();
    signal(9961);
    signal(9962);
    signal(9963);
    save(user, 9961, VetoCode.ALREADY_IN_TRADE, VetoCode.LOW_SCORE);
    save(user, 9962);
    save(other, 9963, VetoCode.PAUSED);

    Map<Long, PreTradeCheck> found = checks.byDecisions(user, List.of(9961L, 9962L, 9963L));

    assertThat(found).containsOnlyKeys(9961L, 9962L);
    PreTradeCheck blocked = found.get(9961L);
    assertThat(blocked.allowed()).isFalse();
    assertThat(blocked.symbol()).isEqualTo(SYMBOL);
    assertThat(blocked.tradingMode()).isEqualTo(TradingMode.EXCHANGE);
    assertThat(blocked.vetoes())
        .extracting(Veto::code)
        .containsExactly(VetoCode.ALREADY_IN_TRADE, VetoCode.LOW_SCORE);
    assertThat(found.get(9962L).allowed()).isTrue();
    assertThat(found.get(9962L).vetoes()).isEmpty();
    assertThat(checks.byDecisions(user, List.of())).isEmpty();
  }

  /** Stores a check the way the autopilot does: allowed when no rule stopped it. */
  private void save(UUID user, long decision, VetoCode... codes) {
    List<Veto> vetoes = List.of(codes).stream().map(c -> new Veto(c, "Test " + c)).toList();
    checks.save(
        new PreTradeCheck(
            null,
            decision,
            user,
            SYMBOL,
            "SHORT",
            null,
            vetoes.isEmpty(),
            DisciplineState.ACTIVE,
            vetoes,
            new BigDecimal("0.5"),
            Instant.now(),
            TradingMode.EXCHANGE));
  }

  /** An account of its own. */
  private UUID user() {
    UUID id = UUID.randomUUID();
    jdbc.update(
        "INSERT INTO app_user (id, email, password_hash, role, status, created_at)"
            + " VALUES (?, ?, 'x', 'USER', 'ACTIVE', now())",
        id,
        id + "@example.com");
    return id;
  }

  /** A decision with a sell signal. */
  private void signal(long decision) {
    jdbc.update(
        "INSERT INTO analysis_run (id, symbol, timeframe, candle_open_time, decided_at,"
            + " close_price, outcome) VALUES (?, ?, '5m', now() - (? * interval '1 hour'),"
            + " now(), 3660, 'SIGNAL')",
        decision,
        SYMBOL,
        decision);
    jdbc.update(
        "INSERT INTO signal (analysis_run_id, symbol, timeframe, direction, setup_type,"
            + " conviction, entry_price, stop_price, target1_price, target2_price, target3_price,"
            + " risk_per_unit, reward_to_risk, size_contracts, risk_amount, notional, leverage,"
            + " capped_by_leverage, reference_equity, status, created_at) VALUES (?, ?, '5m',"
            + " 'SHORT', 'BREAKOUT', 4, 3660, 3670, 3650, 3645, 3640, 10, 2, 5, 1, 1, 1, false,"
            + " 100, 'NEW', now())",
        decision,
        SYMBOL);
  }
}
