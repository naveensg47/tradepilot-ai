package ai.tradepilot.risk.discipline;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.Test;

/**
 * Unit tests for {@link DisciplineRules}, the counting rules shared by live trading and backtests.
 */
class DisciplineRulesTest {

  private static final DisciplineSettings S = DisciplineSettings.defaults();
  private static final Instant T = Instant.parse("2026-12-09T10:00:00Z");

  @Test
  void theDailyLossLimitIsAShareOfEquity() {
    BigDecimal limit = DisciplineRules.lossLimit(new BigDecimal("10000"), S);
    assertThat(limit).isEqualByComparingTo("300");
    assertThat(DisciplineRules.lossLimitHit(new BigDecimal("-300"), limit)).isTrue();
    assertThat(DisciplineRules.lossLimitHit(new BigDecimal("-299.99"), limit)).isFalse();
  }

  @Test
  void tradesPerDayAreCounted() {
    assertThat(DisciplineRules.tradesUsed(3, S)).isFalse();
    assertThat(DisciplineRules.tradesUsed(4, S)).isTrue();
  }

  @Test
  void twoLossesInARowStartACooldown() {
    List<TradeLedger.ClosedTrade> recent =
        List.of(loss(T), loss(T.minusSeconds(600)), win(T.minusSeconds(1200)));
    assertThat(DisciplineRules.lossStreak(recent)).isEqualTo(2);
    assertThat(DisciplineRules.cooldownUntil(recent, S, T.plusSeconds(60)))
        .isEqualTo(T.plusSeconds(3600));
    assertThat(DisciplineRules.cooldownUntil(recent, S, T.plusSeconds(3600))).isNull();
    assertThat(DisciplineRules.cooldownUntil(List.of(loss(T)), S, T)).isNull();
  }

  @Test
  void riskNeverGrowsAfterALoss() {
    TradeLedger.ClosedTrade lostSmall =
        new TradeLedger.ClosedTrade("BTCUSD", T, new BigDecimal("-10"), new BigDecimal("0.25"));
    assertThat(DisciplineRules.allowedRisk(S, lostSmall, new BigDecimal("1")))
        .isEqualByComparingTo("0.25");
    assertThat(DisciplineRules.allowedRisk(S, win(T), new BigDecimal("1")))
        .isEqualByComparingTo("1");
    assertThat(DisciplineRules.allowedRisk(S, null, new BigDecimal("0.3")))
        .isEqualByComparingTo("0.3");
  }

  @Test
  void weakerSetupGetsItsShareOfTheFullRiskNotOfTheAfterLossCap() {
    BigDecimal half = new BigDecimal("0.5");
    assertThat(DisciplineRules.allowedRisk(S, null, new BigDecimal("1"), half))
        .isEqualByComparingTo("0.5");
    assertThat(DisciplineRules.allowedRisk(S, null, new BigDecimal("1"), BigDecimal.ONE))
        .isEqualByComparingTo("1");
    // After a half-size loss (0.5%) a weaker setup stays at half, it does not drop to a quarter.
    assertThat(DisciplineRules.allowedRisk(S, loss(T), new BigDecimal("1"), half))
        .isEqualByComparingTo("0.5");
  }

  @Test
  void aShareAboveOneIsRefused() {
    assertThatThrownBy(
            () -> DisciplineRules.allowedRisk(S, null, BigDecimal.ONE, new BigDecimal("1.5")))
        .isInstanceOf(IllegalArgumentException.class);
  }

  private static TradeLedger.ClosedTrade loss(Instant at) {
    return new TradeLedger.ClosedTrade("BTCUSD", at, new BigDecimal("-25"), new BigDecimal("0.5"));
  }

  private static TradeLedger.ClosedTrade win(Instant at) {
    return new TradeLedger.ClosedTrade("BTCUSD", at, new BigDecimal("40"), new BigDecimal("0.5"));
  }
}
