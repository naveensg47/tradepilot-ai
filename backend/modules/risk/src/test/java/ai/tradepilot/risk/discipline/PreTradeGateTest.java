package ai.tradepilot.risk.discipline;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

import ai.tradepilot.common.domain.Direction;
import java.math.BigDecimal;
import java.time.Duration;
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

  /** A long BTC request with the given score, made {@code ageSeconds} after the candle close. */
  private static PreTradeRequest request(int score, int ageSeconds) {
    return new PreTradeRequest(
        "BTCUSD", Direction.LONG, score, NOW.minusSeconds(ageSeconds), new BigDecimal("0.5"));
  }
}
