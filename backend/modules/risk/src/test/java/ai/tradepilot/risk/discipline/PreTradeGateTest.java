package ai.tradepilot.risk.discipline;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.risk.quality.SetupGrade;
import ai.tradepilot.risk.quality.SetupQuality;
import ai.tradepilot.risk.shared.SharedRiskCap;
import ai.tradepilot.risk.shared.SharedRiskSettings;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.OptionalDouble;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Tests the per-trade checks and the risk cap of the pre-trade gate. */
class PreTradeGateTest extends DisciplineFixture {

  private PreTradeGate gate;

  @BeforeEach
  void setUp() {
    gate = new PreTradeGate(engine, ledger, watchdog, DisciplineProperties.defaults(), clock);
  }

  @Test
  void goodSignalOnAQuietDayPasses() {
    PreTradeVerdict v = gate.check(USER, request(75, 10));

    assertThat(v.allowed()).isTrue();
    assertThat(v.allowedRiskPct()).isEqualByComparingTo("0.5");
  }

  @Test
  void lowScoreIsVetoedWithTheNumbers() {
    PreTradeVerdict v = gate.check(USER, request(55, 10));

    assertThat(v.allowed()).isFalse();
    assertThat(v.vetoes())
        .singleElement()
        .satisfies(veto -> {
          assertThat(veto.code()).isEqualTo(VetoCode.LOW_SCORE);
          assertThat(veto.message()).contains("55").contains("60");
        });
  }

  @Test
  void oldDecisionAndMissingPriceAreBothReported() {
    when(watchdog.lastTickAge("BTCUSD")).thenReturn(Duration.ofSeconds(9));

    PreTradeVerdict v = gate.check(USER, request(80, 90));

    assertThat(v.vetoes())
        .extracting(Veto::code)
        .containsExactly(VetoCode.STALE_DECISION, VetoCode.NO_LIVE_PRICE);
  }

  @Test
  void oneTradePerInstrumentAndAtMostTwoOpen() {
    ledger.open.add("BTCUSD");
    assertThat(gate.check(USER, request(80, 10)).vetoes())
        .extracting(Veto::code)
        .containsExactly(VetoCode.ALREADY_IN_TRADE);

    ledger.open.clear();
    ledger.open.add("XAUTUSD");
    ledger.open.add("ETHUSD");
    assertThat(gate.check(USER, request(80, 10)).vetoes())
        .extracting(Veto::code)
        .containsExactly(VetoCode.MAX_OPEN_POSITIONS);
  }

  @Test
  void blockingStateIsTheFirstVeto() {
    repository.loadOrCreate(USER, DisciplineSettings.defaults(), NOW);
    repository.markKilled(USER, NOW);

    PreTradeVerdict v = gate.check(USER, request(90, 10));

    assertThat(v.state()).isEqualTo(DisciplineState.KILLED);
    assertThat(v.vetoes().getFirst().code()).isEqualTo(VetoCode.KILLED);
  }

  @Test
  void riskNeverRisesAfterALoss() {
    ledger.closed.add(
        new TradeLedger.ClosedTrade(
            "BTCUSD",
            NOW.minus(Duration.ofHours(5)),
            new BigDecimal("-30"),
            new BigDecimal("0.3")));

    assertThat(gate.check(USER, request(80, 10)).allowedRiskPct()).isEqualByComparingTo("0.3");
  }

  @Test
  void secondTradeOnTheSameBetIsSizedDownToTheSharedCap() {
    // 3% per trade by default, so one bet may risk 4.5% in all.
    PreTradeGate capped =
        new PreTradeGate(
            engine,
            ledger,
            watchdog,
            DisciplineProperties.defaults(),
            clock,
            new SharedRiskCap(SharedRiskSettings.defaults(), (a, b) -> OptionalDouble.of(0.8)));
    ledger.open.add("XAUTUSD");
    ledger.openTrades.add(
        new TradeLedger.OpenTrade("XAUTUSD", Direction.LONG, new BigDecimal("4.25")));

    PreTradeVerdict v = capped.check(USER, request(80, 10));

    assertThat(v.allowed()).isTrue();
    assertThat(v.allowedRiskPct()).isEqualByComparingTo("0.25");
  }

  @Test
  void sharedCapUsedUpIsVetoed() {
    PreTradeGate capped =
        new PreTradeGate(
            engine,
            ledger,
            watchdog,
            DisciplineProperties.defaults(),
            clock,
            new SharedRiskCap(SharedRiskSettings.defaults(), (a, b) -> OptionalDouble.of(0.8)));
    ledger.open.add("XAUTUSD");
    ledger.openTrades.add(
        new TradeLedger.OpenTrade("XAUTUSD", Direction.LONG, new BigDecimal("4.5")));

    PreTradeVerdict v = capped.check(USER, request(80, 10));

    assertThat(v.vetoes()).extracting(Veto::code).containsExactly(VetoCode.SHARED_RISK);
    assertThat(v.allowedRiskPct().signum()).isPositive();
  }

  @Test
  void weakerSetupIsSizedAtItsShareAndStillTrades() {
    PreTradeRequest weaker =
        new PreTradeRequest(
            "BTCUSD",
            Direction.LONG,
            80,
            NOW.minusSeconds(10),
            new BigDecimal("0.5"),
            new SetupQuality(SetupGrade.STANDARD, new BigDecimal("0.5"), "weaker"));

    PreTradeVerdict v = gate.check(USER, weaker);

    assertThat(v.allowed()).isTrue();
    assertThat(v.allowedRiskPct()).isEqualByComparingTo("0.25");
  }

  /** A long BTC request with the given score, made {@code ageSeconds} after the candle close. */
  private static PreTradeRequest request(int score, int ageSeconds) {
    return new PreTradeRequest(
        "BTCUSD", Direction.LONG, score, NOW.minusSeconds(ageSeconds), new BigDecimal("0.5"));
  }

  @Test
  void preparedPlanRechecksRealisedGainSleepAndQualityAtEntry() {
    PreTradeRequest prepared =
        new PreTradeRequest(
            "BTCUSD",
            Direction.LONG,
            90,
            NOW.minusSeconds(10),
            new BigDecimal("3"),
            new SetupQuality(SetupGrade.STANDARD, new BigDecimal("0.5"), "standard"));
    assertThat(gate.check(USER, prepared).allowedRiskPct()).isEqualByComparingTo("1.5");
    ledger.close("200", NOW.minusSeconds(5));
    assertThat(gate.check(USER, prepared).allowedRiskPct()).isEqualByComparingTo("0.75");
    new ai.tradepilot.risk.sleep.SleepMode(
            sleepRepository, ai.tradepilot.risk.sleep.SleepProperties.defaults(), clock)
        .awayUntil(USER, NOW.plusSeconds(3600));
    var result = gate.check(USER, prepared);
    assertThat(result.allowed()).isTrue();
    assertThat(result.allowedRiskPct()).isEqualByComparingTo("0.375");
    assertThat(repository.find(USER).orElseThrow().settings().riskPct()).isEqualByComparingTo("3");
  }

  @Test
  void bankedGainDoesNotOverrideSharedCapOrDailyLoss() {
    var capped =
        new PreTradeGate(
            engine,
            ledger,
            watchdog,
            DisciplineProperties.defaults(),
            clock,
            new SharedRiskCap(SharedRiskSettings.defaults(), (a, b) -> OptionalDouble.of(0.8)));
    ledger.close("200", NOW.minusSeconds(5));
    ledger.open.add("XAUTUSD");
    ledger.openTrades.add(
        new TradeLedger.OpenTrade("XAUTUSD", Direction.LONG, new BigDecimal("2.25")));
    assertThat(capped.check(USER, request(90, 10)).vetoes())
        .extracting(Veto::code)
        .contains(VetoCode.SHARED_RISK);
    ledger.close("-3000", NOW.minusSeconds(2));
    assertThat(engine.evaluate(USER).state()).isEqualTo(DisciplineState.LOCKED_FOR_DAY);
  }

  @Test
  void concurrentSignalsSeeTheSameUnreservedSharedBudget() throws Exception {
    engine.evaluate(USER);
    when(watchdog.lastTickAge("XAUTUSD")).thenReturn(Duration.ofMillis(200));
    var cap =
        new PreTradeGate(
            engine,
            ledger,
            watchdog,
            DisciplineProperties.defaults(),
            clock,
            new SharedRiskCap(SharedRiskSettings.defaults(), (a, b) -> OptionalDouble.of(0.8)));
    var start = new java.util.concurrent.CyclicBarrier(2);
    try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
      var attempts =
          java.util.List.of("BTCUSD", "XAUTUSD").stream()
              .map(symbol ->
                  pool.submit(() -> {
                    start.await(5, java.util.concurrent.TimeUnit.SECONDS);
                    return cap.check(
                        USER,
                        new PreTradeRequest(symbol, Direction.LONG, 90, NOW, new BigDecimal("3")));
                  }))
              .toList();
      var first = attempts.get(0).get(10, java.util.concurrent.TimeUnit.SECONDS);
      var second = attempts.get(1).get(10, java.util.concurrent.TimeUnit.SECONDS);
      // Characterize the gate in isolation. Neither fill has reached the ledger yet.
      assertThat(first.allowed()).isTrue();
      assertThat(second.allowed()).isTrue();
      assertThat(first.allowedRiskPct().add(second.allowedRiskPct())).isEqualByComparingTo("6");
    }
  }
}
