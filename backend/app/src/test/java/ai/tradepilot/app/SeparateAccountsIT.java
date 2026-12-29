package ai.tradepilot.app;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.common.domain.TimeRange;
import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.common.exchange.ExchangeVenueSource;
import ai.tradepilot.execution.ledger.ExchangeTradeLedger;
import ai.tradepilot.execution.trade.ExitReason;
import ai.tradepilot.execution.trade.ManagedTrade;
import ai.tradepilot.execution.trade.TradeEvent;
import ai.tradepilot.execution.trade.TradeEventType;
import ai.tradepilot.execution.trade.TradeRepository;
import ai.tradepilot.journal.execution.ExecutionSource;
import ai.tradepilot.journal.funnel.FunnelSource;
import ai.tradepilot.journal.funnel.FunnelStep;
import ai.tradepilot.journal.performance.ClosedTrade;
import ai.tradepilot.journal.performance.GoLiveReadiness;
import ai.tradepilot.journal.performance.PerformanceService;
import ai.tradepilot.journal.performance.PerformanceService.Period;
import ai.tradepilot.journal.performance.PerformanceSource;
import ai.tradepilot.signal.basis.StrategyRecord;
import ai.tradepilot.signal.basis.StrategyRecordReader;
import ai.tradepilot.signal.reentry.JdbcStopOuts;
import ai.tradepilot.signal.reentry.StopOut;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Testcontainers;

/**
 * Testnet and real-money results never count together (ADR-0153), against PostgreSQL: one account
 * with a trade that won on the testnet and one that lost real money. Everything is rolled back,
 * because the tests share one database.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest
@Import(PostgresTestContainer.class)
@Transactional
class SeparateAccountsIT {

  private static final String SYMBOL = "TWOUSD";

  @Autowired private JdbcTemplate jdbc;
  @Autowired private JdbcClient client;
  @Autowired private PerformanceSource performance;
  @Autowired private PerformanceService reports;
  @Autowired private ExecutionSource execution;
  @Autowired private FunnelSource funnel;
  @Autowired private StrategyRecordReader records;
  @Autowired private TradeRepository trades;

  @Test
  void reportsShowOneAccountAtATime() {
    UUID user = user();
    long demo = trade(user, 9901, ExchangeVenue.TESTNET, "5", 3);
    long real = trade(user, 9902, ExchangeVenue.LIVE, "-2", 2);

    assertThat(performance.closedTrades(user, ExchangeVenue.TESTNET, null))
        .extracting(ClosedTrade::id)
        .containsExactly(demo);
    assertThat(performance.closedTrades(user, ExchangeVenue.LIVE, null))
        .extracting(ClosedTrade::id)
        .containsExactly(real);
    assertThat(reports.report(user, ExchangeVenue.LIVE, Period.ALL).netPnl())
        .isEqualByComparingTo("-2");
    assertThat(execution.trades(user, ExchangeVenue.LIVE, null))
        .extracting(t -> t.id())
        .containsExactly(real);
    Instant since = Instant.now().minus(Duration.ofDays(1));
    assertThat(funnel.countBySymbol(FunnelStep.WON, user, ExchangeVenue.TESTNET, since))
        .containsEntry(SYMBOL, 1);
    assertThat(funnel.countBySymbol(FunnelStep.WON, user, ExchangeVenue.LIVE, since)).isEmpty();
    assertThat(funnel.countBySymbol(FunnelStep.FILLED, user, ExchangeVenue.LIVE, since))
        .containsEntry(SYMBOL, 1);
    assertThat(records.all(user, ExchangeVenue.LIVE))
        .singleElement()
        .extracting(StrategyRecord::trades, StrategyRecord::wins)
        .containsExactly(1, 0);
  }

  /** Real-money trades cannot help or hurt the check that decides on real money. */
  @Test
  void theGoLiveCheckCountsTestnetTradesOnly() {
    UUID user = user();
    trade(user, 9911, ExchangeVenue.LIVE, "-2", 2);

    assertThat(reports.readiness(user).tradingSince()).isNull();

    trade(user, 9912, ExchangeVenue.TESTNET, "5", 1);
    GoLiveReadiness after = reports.readiness(user);
    assertThat(after.tradingSince()).isNotNull();
    assertThat(after.checks())
        .filteredOn(c -> c.key().equals("SAMPLE") || c.key().equals("EXPECTANCY"))
        .extracting(GoLiveReadiness.Check::detail)
        .anyMatch(d -> d.startsWith("1 of "))
        .anyMatch(d -> d.contains("+$5.00"));
  }

  /** The drawdown brake halves sizes from these results, so it must not see the other account's. */
  @Test
  void theDrawdownBrakeSeesTheAccountInUseOnly() {
    UUID user = user();
    trade(user, 9921, ExchangeVenue.TESTNET, "-50", 3);
    trade(user, 9922, ExchangeVenue.LIVE, "2", 2);
    Instant since = Instant.now().minus(Duration.ofDays(1));

    assertThat(
            new ExchangeTradeLedger(client, () -> ExchangeVenue.LIVE).closedPnlsSince(user, since))
        .usingElementComparator(BigDecimal::compareTo)
        .containsExactly(new BigDecimal("2"));
    assertThat(new ExchangeTradeLedger(client).closedPnlsSince(user, since))
        .usingElementComparator(BigDecimal::compareTo)
        .containsExactly(new BigDecimal("-50"));
  }

  /** Until Delta answers after a start, the newest trade tells the balance (ADR-0110). */
  @Test
  void theRecordedBalanceIsTheNewestTradesPlusWhatClosedSince() {
    UUID user = user();
    ExchangeTradeLedger ledger = new ExchangeTradeLedger(client);
    assertThat(ledger.recordedBalance(user)).isEmpty();

    trade(user, 9951, ExchangeVenue.TESTNET, "-7", 4);
    long newest = trade(user, 9952, ExchangeVenue.TESTNET, "3", 1);
    long real = trade(user, 9953, ExchangeVenue.LIVE, "1", 0);
    jdbc.update("UPDATE trade SET equity_at_entry = 170 WHERE id = ?", newest);
    jdbc.update("UPDATE trade SET equity_at_entry = 50 WHERE id = ?", real);

    assertThat(ledger.recordedBalance(user).orElseThrow()).isEqualByComparingTo("173");
  }

  @Test
  void aTestnetStopOutIsNotTriedAgainWithRealMoney() {
    UUID user = user();
    long demo = trade(user, 9931, ExchangeVenue.TESTNET, "-2", 2);
    Instant since = Instant.now().minus(Duration.ofDays(1));

    assertThat(stopOuts(ExchangeVenue.LIVE).since(SYMBOL, since)).isEmpty();
    assertThat(stopOuts(ExchangeVenue.TESTNET).since(SYMBOL, since))
        .extracting(StopOut::tradeId)
        .containsExactly(demo);
  }

  @Test
  void theTradeListFiltersFinishedTradesButNeverHidesARunningOne() {
    UUID user = user();
    long demo = trade(user, 9941, ExchangeVenue.TESTNET, "5", 3);
    long real = trade(user, 9942, ExchangeVenue.LIVE, "-2", 2);

    assertThat(trades.recent(user, ExchangeVenue.TESTNET, TimeRange.ANY, 50))
        .extracting(ManagedTrade::id)
        .containsExactly(demo);
    assertThat(trades.recent(user, null, TimeRange.ANY, 50)).hasSize(2);

    jdbc.update("UPDATE trade SET status = 'OPEN', closed_at = NULL WHERE id = ?", real);
    assertThat(trades.recent(user, ExchangeVenue.TESTNET, TimeRange.ANY, 50))
        .extracting(ManagedTrade::id)
        .containsExactlyInAnyOrder(demo, real);
  }

  /** ADR-0154: only this account's results are checked, and a corrected one keeps its old value. */
  @Test
  void aCorrectedResultKeepsItsDayAndTheOldValueAndIsNotCheckedAgain() {
    UUID user = user();
    long demo = trade(user, 9951, ExchangeVenue.TESTNET, "5", 3);
    trade(user, 9952, ExchangeVenue.LIVE, "-2", 2);
    Instant now = Instant.now();

    ManagedTrade found =
        trades.closedUncorrected(user, ExchangeVenue.TESTNET, now).stream()
            .reduce((a, b) -> null)
            .orElseThrow();
    assertThat(found.id()).isEqualTo(demo);
    trades.updateWithEvent(
        found.corrected(
            found.entryPrice(),
            new BigDecimal("0.1"),
            new BigDecimal("-3"),
            ExitReason.STOP_LOSS,
            "Result corrected",
            now),
        TradeEventType.RESULT_CORRECTED,
        "Before: 5",
        now);

    ManagedTrade after = trades.find(demo).orElseThrow();
    assertThat(after.pnl()).isEqualByComparingTo("-3");
    assertThat(after.closedAt()).isEqualTo(found.closedAt());
    assertThat(trades.events(demo)).last().extracting(TradeEvent::detail).isEqualTo("Before: 5");
    assertThat(trades.closedUncorrected(user, ExchangeVenue.TESTNET, now)).isEmpty();
  }

  /** The stop-out reader while one Delta account is in use. */
  @SuppressWarnings("unchecked")
  private JdbcStopOuts stopOuts(ExchangeVenue inUse) {
    ObjectProvider<ExchangeVenueSource> venues = mock(ObjectProvider.class);
    when(venues.getIfAvailable()).thenReturn(() -> inUse);
    return new JdbcStopOuts(client, venues);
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

  /** A trade of the AI's own that ended at its stop some hours ago; returns its id. */
  private long trade(UUID user, long decision, ExchangeVenue venue, String pnl, int hoursAgo) {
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
    Long check =
        jdbc.queryForObject(
            "INSERT INTO pre_trade_check (decision_id, user_id, allowed, state, vetoes,"
                + " allowed_risk_pct, checked_at, trading_mode) VALUES (?, ?, true, 'ACTIVE',"
                + " '[]', 1, now(), 'EXCHANGE') RETURNING id",
            Long.class,
            decision,
            user);
    return jdbc.queryForObject(
        "INSERT INTO trade (pre_trade_check_id, decision_id, user_id, symbol, direction, status,"
            + " client_order_id, contracts, filled_contracts, planned_entry, entry_price,"
            + " stop_price, take_profit_price, risk_pct, risk_amount, pnl, exit_reason,"
            + " entry_expires_at, created_at, updated_at, opened_at, closed_at, venue)"
            + " VALUES (?, ?, ?, ?, 'SHORT', 'CLOSED', ?, 5, 5, 3660, 3660, 3670, 3640, 1, 2, ?,"
            + " 'STOP_LOSS', now(), now() - (? * interval '1 hour'), now(),"
            + " now() - (? * interval '1 hour'), now() - (? * interval '1 hour'), ?) RETURNING id",
        Long.class,
        check,
        decision,
        user,
        SYMBOL,
        "sa-" + check,
        new BigDecimal(pnl),
        hoursAgo + 1,
        hoursAgo + 1,
        hoursAgo,
        venue.name());
  }
}
