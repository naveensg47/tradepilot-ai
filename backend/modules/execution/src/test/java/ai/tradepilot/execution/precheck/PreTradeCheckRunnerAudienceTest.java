package ai.tradepilot.execution.precheck;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.execution.autopilot.BracketOrderPlacer;
import ai.tradepilot.execution.autopilot.TradingAccountService;
import ai.tradepilot.execution.autopilot.TradingMode;
import ai.tradepilot.execution.manager.TrialMakesWay;
import ai.tradepilot.risk.discipline.DisciplineEngine;
import ai.tradepilot.risk.discipline.DisciplineProfile;
import ai.tradepilot.risk.discipline.DisciplineSettings;
import ai.tradepilot.risk.discipline.DisciplineState;
import ai.tradepilot.risk.discipline.ExchangeSyncStatus;
import ai.tradepilot.risk.discipline.PreTradeGate;
import ai.tradepilot.risk.discipline.PreTradeVerdict;
import ai.tradepilot.risk.discipline.Veto;
import ai.tradepilot.risk.discipline.VetoCode;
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
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/**
 * A re-entry after a wick stop-out is checked only for the account whose trade was stopped (IR-10);
 * a market read is checked for every account.
 */
class PreTradeCheckRunnerAudienceTest {

  private static final Instant CANDLE = Instant.parse("2026-12-16T09:00:00Z");
  private static final Instant NOW = CANDLE.plus(Duration.ofMinutes(5)).plusSeconds(2);
  private static final UUID OWNER = UUID.fromString("00000000-0000-0000-0000-00000000000a");
  private static final UUID OTHER = UUID.fromString("00000000-0000-0000-0000-00000000000b");

  private final PreTradeGate gate = mock(PreTradeGate.class);
  private final DisciplineEngine engine = mock(DisciplineEngine.class);
  private final PreTradeCheckRepository checks = mock(PreTradeCheckRepository.class);
  private final SignalSettings signals = mock(SignalSettings.class);
  private final TradingAccountService accounts = mock(TradingAccountService.class);
  private final BracketOrderPlacer placer = mock(BracketOrderPlacer.class);
  private final SetupQualityRule quality = mock(SetupQualityRule.class);
  private final ExchangeSyncStatus sync = mock(ExchangeSyncStatus.class);
  private final TrialMakesWay trial = mock(TrialMakesWay.class);

  @BeforeEach
  void setUp() {
    when(engine.accounts())
        .thenReturn(
            List.of(
                new DisciplineProfile(
                    OWNER, DisciplineSettings.defaults(), null, null, DisciplineState.ACTIVE, NOW),
                new DisciplineProfile(
                    OTHER,
                    DisciplineSettings.defaults(),
                    null,
                    null,
                    DisciplineState.ACTIVE,
                    NOW)));
    when(signals.riskPct()).thenReturn(new BigDecimal("3"));
    when(quality.grade(anyInt(), any(), any())).thenReturn(SetupQuality.UNGRADED);
    when(accounts.modeOf(any())).thenReturn(TradingMode.PAPER);
    when(gate.check(any(), any()))
        .thenReturn(new PreTradeVerdict(true, DisciplineState.ACTIVE, List.of(), BigDecimal.ONE));
    when(checks.save(any())).thenReturn(Optional.of(1L));
  }

  @Test
  void aReEntryIsCheckedOnlyForTheStoppedTradesOwner() {
    runner(id -> id == 7L ? Optional.of(OWNER) : Optional.empty())
        .onSignalCreated(new SignalCreatedEvent(signal(7L)));

    verify(gate).check(eq(OWNER), any());
    verify(gate, never()).check(eq(OTHER), any());
    verify(checks, times(1)).save(any());
  }

  @Test
  void aMarketReadIsCheckedForEveryAccount() {
    runner(id -> Optional.empty()).onSignalCreated(new SignalCreatedEvent(signal(8L)));

    verify(gate).check(eq(OWNER), any());
    verify(gate).check(eq(OTHER), any());
  }

  @Test
  void aReEntryWhoseOwnerHasNoProfileIsCheckedForNobody() {
    UUID gone = UUID.fromString("00000000-0000-0000-0000-00000000000c");
    runner(id -> Optional.of(gone)).onSignalCreated(new SignalCreatedEvent(signal(9L)));

    verify(gate, never()).check(any(), any());
  }

  /** ADR-0146: only real testnet orders count for the sideways trial. */
  @Test
  void theSidewaysTrialMakesNoPaperTrades() {
    runner(id -> Optional.empty())
        .onSignalCreated(new SignalCreatedEvent(signal(10L, SetupType.RANGE_TRIAL)));

    verify(gate, never()).check(any(), any());
    verify(checks, never()).save(any());
  }

  /** ADR-0168: a news trade may pass the news pause, and risks at most 1%. */
  @Test
  void aNewsTradeIsMarkedAndKeptSmall() {
    when(accounts.modeOf(any())).thenReturn(TradingMode.EXCHANGE);
    runner(id -> Optional.empty())
        .onSignalCreated(new SignalCreatedEvent(signal(11L, SetupType.NEWS_FIRST_MOVE)));

    verify(gate)
        .check(
            eq(OWNER),
            argThat(r -> r.newsTrade() && r.requestedRiskPct().compareTo(BigDecimal.ONE) == 0));
  }

  /** ADR-0209: gold's night return risks at most 1% too, but waits out news like other trades. */
  @Test
  void goldsNightReturnIsKeptSmallAndHasNoOtherException() {
    when(accounts.modeOf(any())).thenReturn(TradingMode.EXCHANGE);
    runner(id -> Optional.empty())
        .onSignalCreated(new SignalCreatedEvent(signal(17L, SetupType.GOLD_NIGHT_RETURN)));

    verify(gate)
        .check(
            eq(OWNER),
            argThat(r -> !r.newsTrade() && r.requestedRiskPct().compareTo(BigDecimal.ONE) == 0));
  }

  /**
   * ADR-0173: only the sideways trial's trade is in the way, so it ends and the gate runs again.
   */
  @Test
  void theTrialMakesRoomAndTheSignalIsCheckedAgain() {
    exchangeAccountOfOwner();
    when(gate.check(eq(OWNER), any())).thenReturn(blocked(VetoCode.ALREADY_IN_TRADE), allowed());
    when(trial.free(OWNER, "XAUTUSD")).thenReturn(true);

    runner(id -> Optional.of(OWNER)).onSignalCreated(new SignalCreatedEvent(signal(12L)));

    verify(gate, times(2)).check(eq(OWNER), any());
    verify(checks).save(argThat(c -> c.allowed()));
  }

  @Test
  void theSignalStaysBlockedWhenTheMarketIsNotFreed() {
    exchangeAccountOfOwner();
    when(gate.check(eq(OWNER), any())).thenReturn(blocked(VetoCode.ALREADY_IN_TRADE));

    runner(id -> Optional.of(OWNER)).onSignalCreated(new SignalCreatedEvent(signal(13L)));

    verify(trial).free(OWNER, "XAUTUSD");
    verify(gate, times(1)).check(eq(OWNER), any());
    verify(checks).save(argThat(c -> !c.allowed()));
  }

  @Test
  void aSignalBlockedForAnotherReasonNeverEndsTheTrialsTrade() {
    exchangeAccountOfOwner();
    when(gate.check(eq(OWNER), any()))
        .thenReturn(blocked(VetoCode.ALREADY_IN_TRADE, VetoCode.LOW_SCORE));

    runner(id -> Optional.of(OWNER)).onSignalCreated(new SignalCreatedEvent(signal(14L)));

    verify(trial, never()).free(any(), any());
  }

  @Test
  void neitherTheTrialItselfNorAPaperTradeEndsTheTrialsTrade() {
    when(gate.check(any(), any())).thenReturn(blocked(VetoCode.ALREADY_IN_TRADE));
    runner(id -> Optional.of(OWNER)).onSignalCreated(new SignalCreatedEvent(signal(15L)));
    exchangeAccountOfOwner();
    runner(id -> Optional.of(OWNER))
        .onSignalCreated(new SignalCreatedEvent(signal(16L, SetupType.RANGE_TRIAL)));

    verify(trial, never()).free(any(), any());
  }

  /** The owner trades on the exchange. */
  private void exchangeAccountOfOwner() {
    when(accounts.modeOf(OWNER)).thenReturn(TradingMode.EXCHANGE);
    when(sync.readyForEntry(OWNER)).thenReturn(true);
  }

  /** A verdict that lets the trade through. */
  private static PreTradeVerdict allowed() {
    return new PreTradeVerdict(true, DisciplineState.ACTIVE, List.of(), BigDecimal.ONE);
  }

  /** A verdict that blocks the trade for these reasons. */
  private static PreTradeVerdict blocked(VetoCode... codes) {
    return new PreTradeVerdict(
        false,
        DisciplineState.ACTIVE,
        Arrays.stream(codes).map(c -> new Veto(c, "blocked")).toList(),
        BigDecimal.ZERO);
  }

  /** The runner with mocks, a real entry lock and the given audience. */
  private PreTradeCheckRunner runner(DecisionAudience audience) {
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
        new EntryLock(Duration.ofSeconds(1)),
        audience,
        trial);
  }

  /** A long gold signal on the 5m candle. */
  private static Decision signal(long id) {
    return signal(id, SetupType.TREND_PULLBACK);
  }

  /** The same signal of another kind of setup. */
  private static Decision signal(long id, SetupType setup) {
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
            setup,
            4,
            levels,
            null,
            new BigDecimal("10000"),
            SignalTracking.created(),
            null);
    return new Decision(
        id,
        "XAUTUSD",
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
