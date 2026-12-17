package ai.tradepilot.execution.precheck;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.execution.autopilot.BracketOrderPlacer;
import ai.tradepilot.execution.autopilot.TradingAccountService;
import ai.tradepilot.execution.autopilot.TradingMode;
import ai.tradepilot.risk.discipline.DisciplineEngine;
import ai.tradepilot.risk.discipline.DisciplineProfile;
import ai.tradepilot.risk.discipline.DisciplineSettings;
import ai.tradepilot.risk.discipline.DisciplineState;
import ai.tradepilot.risk.discipline.ExchangeSyncStatus;
import ai.tradepilot.risk.discipline.PreTradeGate;
import ai.tradepilot.risk.discipline.PreTradeVerdict;
import ai.tradepilot.risk.quality.SetupQuality;
import ai.tradepilot.risk.quality.SetupQualityRule;
import ai.tradepilot.signal.SignalSettings;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.DecisionOutcome;
import ai.tradepilot.signal.decision.SignalCreatedEvent;
import ai.tradepilot.signal.decision.SignalTracking;
import ai.tradepilot.signal.decision.TradeSignal;
import ai.tradepilot.signal.levels.TradeLevels;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * Two signals for one account that arrive together are admitted one after the other (ADR-0075): the
 * second check only starts after the first one's record and order are done, so it sees the first
 * trade (Sprint 01.1 finding F1: BTC and gold both allowed 3% against a 4.5% shared cap).
 */
class PreTradeCheckRunnerConcurrencyTest {

  private static final Instant CANDLE = Instant.parse("2026-12-16T09:00:00Z");
  private static final Instant NOW = CANDLE.plus(Duration.ofMinutes(5)).plusSeconds(2);
  private static final UUID USER = UUID.fromString("00000000-0000-0000-0000-000000000042");

  private final PreTradeGate gate = mock(PreTradeGate.class);
  private final DisciplineEngine engine = mock(DisciplineEngine.class);
  private final PreTradeCheckRepository checks = mock(PreTradeCheckRepository.class);
  private final SignalSettings signals = mock(SignalSettings.class);
  private final TradingAccountService accounts = mock(TradingAccountService.class);
  private final BracketOrderPlacer placer = mock(BracketOrderPlacer.class);
  private final SetupQualityRule quality = mock(SetupQualityRule.class);
  private final ExchangeSyncStatus sync = mock(ExchangeSyncStatus.class);

  private final AtomicInteger inside = new AtomicInteger();
  private final AtomicInteger mostInside = new AtomicInteger();
  private final AtomicLong ids = new AtomicLong();

  /** Every account check takes a while and records how many checks overlapped. */
  @BeforeEach
  void setUp() {
    when(engine.accounts())
        .thenReturn(
            List.of(
                new DisciplineProfile(
                    USER, DisciplineSettings.defaults(), null, null, DisciplineState.ACTIVE, NOW)));
    when(signals.riskPct()).thenReturn(new BigDecimal("3"));
    when(quality.grade(anyInt(), any(), any())).thenReturn(SetupQuality.UNGRADED);
    when(accounts.modeOf(USER)).thenReturn(TradingMode.PAPER);
    when(gate.check(eq(USER), any()))
        .thenAnswer(i -> {
          mostInside.accumulateAndGet(inside.incrementAndGet(), Math::max);
          Thread.sleep(150);
          return new PreTradeVerdict(true, DisciplineState.ACTIVE, List.of(), BigDecimal.ONE);
        });
    when(checks.save(any()))
        .thenAnswer(i -> {
          inside.decrementAndGet();
          return Optional.of(ids.incrementAndGet());
        });
  }

  @Test
  void btcAndGoldSignalsForOneAccountAreAdmittedOneAtATime() throws Exception {
    PreTradeCheckRunner runner = runner(Duration.ofSeconds(5));
    CyclicBarrier start = new CyclicBarrier(2);
    try (var pool = Executors.newFixedThreadPool(2)) {
      List<Future<?>> done =
          List.of("BTCUSD", "XAUTUSD").stream()
              .<Future<?>>map(symbol ->
                  pool.submit(() -> {
                    start.await(5, TimeUnit.SECONDS);
                    runner.onSignalCreated(new SignalCreatedEvent(signal(symbol)));
                    return null;
                  }))
              .toList();
      for (Future<?> f : done) {
        f.get(10, TimeUnit.SECONDS);
      }
    }
    verify(gate, times(2)).check(eq(USER), any());
    assertThat(mostInside.get()).isEqualTo(1);
  }

  @Test
  void anEntryThatCannotGetItsTurnIsSkippedNotRunAlongside() throws Exception {
    PreTradeCheckRunner runner = runner(Duration.ofMillis(20));
    CyclicBarrier start = new CyclicBarrier(2);
    try (var pool = Executors.newFixedThreadPool(2)) {
      List<Future<?>> done =
          List.of("BTCUSD", "BTCUSD").stream()
              .<Future<?>>map(symbol ->
                  pool.submit(() -> {
                    start.await(5, TimeUnit.SECONDS);
                    runner.onSignalCreated(new SignalCreatedEvent(signal(symbol)));
                    return null;
                  }))
              .toList();
      for (Future<?> f : done) {
        f.get(10, TimeUnit.SECONDS);
      }
    }
    // The second same-market signal waited 20 ms, found the first still running, and was skipped.
    verify(gate, times(1)).check(eq(USER), any());
    assertThat(mostInside.get()).isEqualTo(1);
  }

  /** The runner with mocks around a real {@link EntryLock}. */
  private PreTradeCheckRunner runner(Duration wait) {
    return new PreTradeCheckRunner(
        gate,
        engine,
        checks,
        signals,
        accounts,
        placer,
        Clock.fixed(NOW, ZoneOffset.UTC),
        quality,
        sync,
        new EntryLock(wait));
  }

  /** A long signal on the 5m candle for the given market. */
  private static Decision signal(String symbol) {
    TradeLevels levels =
        new TradeLevels(
            new BigDecimal("100"),
            new BigDecimal("99"),
            new BigDecimal("101"),
            new BigDecimal("102"),
            new BigDecimal("103"),
            new BigDecimal("1"),
            new BigDecimal("3"),
            null);
    TradeSignal signal =
        new TradeSignal(
            Direction.LONG,
            SetupType.TREND_PULLBACK,
            4,
            levels,
            null,
            new BigDecimal("10000"),
            SignalTracking.created(),
            null);
    return new Decision(
        symbol.equals("BTCUSD") ? 1L : 2L,
        symbol,
        Timeframe.M5,
        CANDLE,
        NOW,
        new BigDecimal("100"),
        null,
        null,
        null,
        null,
        DecisionOutcome.SIGNAL,
        null,
        null,
        null,
        null,
        null,
        signal);
  }
}
