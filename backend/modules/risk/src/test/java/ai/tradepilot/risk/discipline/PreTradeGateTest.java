package ai.tradepilot.risk.discipline;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.risk.quality.SetupGrade;
import ai.tradepilot.risk.quality.SetupQuality;
import ai.tradepilot.risk.results.ResultsSizeSettings;
import ai.tradepilot.risk.results.ResultsSizer;
import ai.tradepilot.risk.results.TradeResult;
import ai.tradepilot.risk.shared.SharedRiskCap;
import ai.tradepilot.risk.shared.SharedRiskSettings;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.Collections;
import java.util.List;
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

  @org.junit.jupiter.params.ParameterizedTest
  @org.junit.jupiter.params.provider.CsvSource({
    "BTCUSD,LONG",
    "BTCUSD,SHORT",
    "XAUTUSD,LONG",
    "XAUTUSD,SHORT"
  })
  void sharedGateRechecksLimitsForScoredPlans(String symbol, Direction side) {
    // Both AI and adopted plans carry a checklist. Neither is a score-exempt fixed rule.
    var plan =
        new PreTradeRequest(
            symbol,
            side,
            90,
            NOW.minusSeconds(10),
            new BigDecimal("0.5"),
            SetupQuality.UNGRADED,
            false);
    var accepted = gate.check(USER, plan);
    assertThat(accepted.allowed()).isTrue();
    assertThat(accepted.allowedRiskPct()).isEqualByComparingTo("0.5");
    ledger.open.add(symbol);
    assertThat(gate.check(USER, plan).vetoes())
        .extracting(Veto::code)
        .contains(VetoCode.ALREADY_IN_TRADE);
    ledger.open.clear();
    when(watchdog.lastTickAge(symbol)).thenReturn(Duration.ofSeconds(9));
    assertThat(gate.check(USER, plan).vetoes())
        .extracting(Veto::code)
        .contains(VetoCode.NO_LIVE_PRICE);
    syncProblems.put(USER, "Unverified position");
    assertThat(gate.fence(USER, plan, accepted.allowedRiskPct())).isPresent();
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
  void aFixedRuleNeedsNoScoreButMeetsEveryOtherCheck() {
    PreTradeRequest rule =
        new PreTradeRequest(
            "BTCUSD",
            Direction.LONG,
            null,
            NOW.minusSeconds(10),
            new BigDecimal("0.5"),
            SetupQuality.UNGRADED,
            true);
    assertThat(gate.check(USER, rule).allowed()).isTrue();

    ledger.open.add("BTCUSD");
    assertThat(gate.check(USER, rule).vetoes())
        .extracting(Veto::code)
        .containsExactly(VetoCode.ALREADY_IN_TRADE);
  }

  /** ADR-0168: only the pause around the news itself is lifted, and only for a news trade. */
  @Test
  void aNewsTradePassesTheNewsPauseAndNothingElse() {
    when(calendar.highImpactBetween(any(), any()))
        .thenReturn(List.of(highImpact("CPI m/m", NOW.minusSeconds(5))));
    assertThat(gate.check(USER, request(90, 10)).vetoes())
        .extracting(Veto::code)
        .containsExactly(VetoCode.BLACKOUT);
    PreTradeVerdict v = gate.check(USER, newsTrade());
    assertThat(v.allowed()).isTrue();
    assertThat(gate.fence(USER, newsTrade(), v.allowedRiskPct())).isEmpty();

    syncProblems.put(USER, "A trade does not match.");
    assertThat(gate.check(USER, newsTrade()).vetoes())
        .extracting(Veto::code)
        .containsExactly(VetoCode.PAUSED);
    assertThat(gate.fence(USER, newsTrade(), v.allowedRiskPct())).isPresent();
    syncProblems.clear();

    repository.markKilled(USER, NOW);
    assertThat(gate.check(USER, newsTrade()).allowed()).isFalse();
  }

  private static PreTradeRequest newsTrade() {
    return new PreTradeRequest(
        "XAUTUSD",
        Direction.LONG,
        null,
        NOW,
        new BigDecimal("0.5"),
        SetupQuality.UNGRADED,
        true,
        null,
        true);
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

  /** ADR-0127: with a 30% setting, half of it (15%) is still far above what a signal asks for. */
  @Test
  void safetyModesShrinkTheTradeWhateverTheRiskSetting() {
    repository.loadOrCreate(USER, DisciplineSettings.defaults(), NOW);
    repository.updateSetting(USER, DisciplineSetting.RISK_PCT, new BigDecimal("30"), NOW);
    PreTradeVerdict usual = gate.check(USER, sharedRequest("0.5"));
    assertThat(usual.allowedRiskPct()).isEqualByComparingTo("1.5");
    assertThat(usual.usualRiskPct()).isEqualByComparingTo("1.5");

    ledger.close("200", NOW.minusSeconds(5)); // a good day: half size
    PreTradeVerdict goodDay = gate.check(USER, sharedRequest("0.5"));
    assertThat(goodDay.allowed()).isTrue();
    assertThat(goodDay.allowedRiskPct()).isEqualByComparingTo("0.75");
    assertThat(goodDay.usualRiskPct()).isEqualByComparingTo("1.5");
    assertThat(gate.fence(USER, sharedRequest("0.5"), goodDay.allowedRiskPct())).isEmpty();
    // An approval made just before the mode came on is stale.
    assertThat(gate.fence(USER, sharedRequest("0.5"), usual.allowedRiskPct())).isPresent();
    assertThat(repository.find(USER).orElseThrow().settings().riskPct()).isEqualByComparingTo("30");
  }

  /** ADR-0127: Recovery mode and a good day together make a quarter of the usual size. */
  @Test
  void recoveryModeAndAGoodDayTogetherAreAQuarter() {
    repository.loadOrCreate(USER, DisciplineSettings.defaults(), NOW);
    repository.updateSetting(USER, DisciplineSetting.RISK_PCT, new BigDecimal("30"), NOW);
    ledger.close("400", NOW.minus(Duration.ofDays(3)));
    ledger.close("-1200", NOW.minus(Duration.ofDays(2)));
    assertThat(gate.check(USER, sharedRequest("1")).usualRiskPct()).isEqualByComparingTo("3");
    ledger.close("200", NOW.minus(Duration.ofHours(1)));

    PreTradeVerdict v = gate.check(USER, sharedRequest("1"));

    assertThat(v.allowedRiskPct()).isEqualByComparingTo("0.75");
    assertThat(v.usualRiskPct()).isEqualByComparingTo("3");
    assertThat(engine.evaluate(USER).tradeRiskPct(new BigDecimal("3")))
        .isEqualByComparingTo("0.75");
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

  /**
   * A signal dated after this server's clock is refused (ADR-0075); a few seconds of clock drift is
   * allowed. Shared-cap admission under concurrency is tested in {@code
   * PreTradeCheckRunnerConcurrencyTest}, where the entry lock lives.
   */
  @Test
  void aSignalFromTheFutureIsRefusedButSmallDriftIsNot() {
    assertThat(gate.check(USER, request(90, -120)).vetoes())
        .extracting(Veto::code)
        .contains(VetoCode.STALE_DECISION);
    assertThat(gate.check(USER, request(90, -3)).allowed()).isTrue();
  }

  /** A request at the trader's 3% with the given share of it, made 10 s after the close. */
  private static PreTradeRequest sharedRequest(String share) {
    return new PreTradeRequest(
        "BTCUSD",
        Direction.LONG,
        90,
        NOW.minusSeconds(10),
        new BigDecimal("3"),
        new SetupQuality(SetupGrade.STANDARD, new BigDecimal(share), "standard"));
  }

  /**
   * IR-05: a risk that rounds to zero after every share and overlay is vetoed with its own code,
   * and the stored figure stays positive (the check table refuses zero), never above the setting.
   */
  @Test
  void aRiskThatRoundsToZeroIsVetoedNotSent() {
    repository.loadOrCreate(USER, DisciplineSettings.defaults(), NOW);
    repository.updateSetting(USER, DisciplineSetting.RISK_PCT, new BigDecimal("0.1"), NOW);

    PreTradeVerdict v = gate.check(USER, sharedRequest("0.0001"));

    assertThat(v.allowed()).isFalse();
    assertThat(v.vetoes()).extracting(Veto::code).containsExactly(VetoCode.RISK_TOO_SMALL);
    assertThat(v.allowedRiskPct()).isPositive().isLessThanOrEqualTo(new BigDecimal("0.1"));
  }

  /** IR-05: tiny but positive risk after combined overlays still trades, rounded down only. */
  @Test
  void combinedOverlaysOnATinySettingStayPositiveAndNeverRoundUp() {
    repository.loadOrCreate(USER, DisciplineSettings.defaults(), NOW);
    repository.updateSetting(USER, DisciplineSetting.RISK_PCT, new BigDecimal("0.3"), NOW);
    ledger.close("200", NOW.minusSeconds(5));
    new ai.tradepilot.risk.sleep.SleepMode(
            sleepRepository, ai.tradepilot.risk.sleep.SleepProperties.defaults(), clock)
        .awayUntil(USER, NOW.plusSeconds(3600));

    // Sleep halves 0.3 to 0.15, the good day halves again (floored at the 0.1 setting minimum,
    // ADR-0052/0072), and a 1/3 share leaves 0.0333 after rounding DOWN.
    PreTradeVerdict v = gate.check(USER, sharedRequest("0.3333"));

    assertThat(v.allowed()).isTrue();
    assertThat(v.allowedRiskPct()).isEqualByComparingTo("0.0333");
  }

  /** IR-14: an approval that still holds passes the fence. */
  @Test
  void theFencePassesAnUnchangedApproval() {
    PreTradeVerdict v = gate.check(USER, sharedRequest("1"));

    assertThat(gate.fence(USER, sharedRequest("1"), v.allowedRiskPct())).isEmpty();
  }

  /** IR-14: a good day switching to half size between check and send blocks the stale approval. */
  @Test
  void aGoodDayBetweenCheckAndSendBlocksTheOrder() {
    PreTradeVerdict v = gate.check(USER, sharedRequest("1"));
    assertThat(v.allowedRiskPct()).isEqualByComparingTo("3");

    ledger.close("250", NOW.minusSeconds(1));

    assertThat(gate.fence(USER, sharedRequest("1"), v.allowedRiskPct()))
        .hasValueSatisfying(why -> assertThat(why).contains("1.5").contains("3"));
  }

  /** IR-14: sleep mode switched on between check and send blocks the stale approval. */
  @Test
  void sleepBetweenCheckAndSendBlocksTheOrder() {
    PreTradeVerdict v = gate.check(USER, sharedRequest("1"));
    new ai.tradepilot.risk.sleep.SleepMode(
            sleepRepository, ai.tradepilot.risk.sleep.SleepProperties.defaults(), clock)
        .awayUntil(USER, NOW.plusSeconds(3600));

    assertThat(gate.fence(USER, sharedRequest("1"), v.allowedRiskPct())).isPresent();
  }

  /** IR-14: the kill switch or a day locked by a loss between check and send blocks the order. */
  @Test
  void aKillOrALockBetweenCheckAndSendBlocksTheOrder() {
    PreTradeVerdict v = gate.check(USER, sharedRequest("1"));
    ledger.close("-500", NOW.minusSeconds(1));

    assertThat(gate.fence(USER, sharedRequest("1"), v.allowedRiskPct()))
        .hasValueSatisfying(why -> assertThat(why).startsWith("Your limits changed"));

    repository.markKilled(USER, NOW);
    assertThat(gate.fence(USER, sharedRequest("1"), v.allowedRiskPct())).isPresent();
  }

  /** IR-14: a signal that went stale while the order was being prepared is not sent. */
  @Test
  void aSignalThatWentStaleBeforeSendingIsBlocked() {
    PreTradeVerdict v = gate.check(USER, sharedRequest("1"));
    clock.set(NOW.plus(DisciplineProperties.defaults().maxDecisionAge()));

    assertThat(gate.fence(USER, sharedRequest("1"), v.allowedRiskPct()))
        .hasValueSatisfying(why -> assertThat(why).contains("old"));
  }

  /** IR-14: the trade's own row on this market does not count against itself in the shared cap. */
  @Test
  void theFenceIgnoresTheTradesOwnRowAndNeverRaisesRisk() {
    PreTradeGate capped =
        new PreTradeGate(
            engine,
            ledger,
            watchdog,
            DisciplineProperties.defaults(),
            clock,
            new SharedRiskCap(SharedRiskSettings.defaults(), (a, b) -> OptionalDouble.of(0.8)));
    PreTradeVerdict v = capped.check(USER, sharedRequest("1"));
    ledger.open.add("BTCUSD");
    ledger.openTrades.add(new TradeLedger.OpenTrade("BTCUSD", Direction.LONG, v.allowedRiskPct()));

    assertThat(capped.fence(USER, sharedRequest("1"), v.allowedRiskPct())).isEmpty();
    // A looser limit now (approved at 1%) is not a reason to block, and the fence never resizes up.
    assertThat(capped.fence(USER, sharedRequest("1"), new BigDecimal("1"))).isEmpty();
  }

  /** ADR-0138: a market that lost lately trades at half size, with the reason, and still trades. */
  @Test
  void aLosingMarketTradesAtHalfSize() {
    losingMarket();

    PreTradeVerdict v = sizedByResults().check(USER, sharedRequest("1"));

    assertThat(v.allowed()).isTrue();
    assertThat(v.allowedRiskPct()).isEqualByComparingTo("1.5");
    assertThat(v.usualRiskPct()).isEqualByComparingTo("3");
    assertThat(v.results().share()).isEqualByComparingTo("0.5");
    assertThat(v.cutWhy()).contains("last 10 trades lost money");
    assertThat(sizedByResults().fence(USER, sharedRequest("1"), v.allowedRiskPct())).isEmpty();
  }

  /** ADR-0138: with safety modes the cut stops at a quarter, so cuts do not pile up. */
  @Test
  void cutsForResultsAndSafetyModesStopAtAQuarter() {
    losingMarket();
    ledger.close("200", NOW.minus(Duration.ofHours(1))); // a good day: half size
    PreTradeVerdict one = sizedByResults().check(USER, sharedRequest("1"));
    assertThat(one.allowedRiskPct()).isEqualByComparingTo("0.75");
    assertThat(one.usualRiskPct()).isEqualByComparingTo("3");
    assertThat(one.cutWhy()).startsWith("a safety mode is on and ");

    ledger.closed.clear();
    ledger.close("400", NOW.minus(Duration.ofDays(3)));
    ledger.close("-1200", NOW.minus(Duration.ofDays(2)));
    ledger.close("200", NOW.minus(Duration.ofHours(1))); // Recovery mode as well: already a quarter
    PreTradeVerdict two = sizedByResults().check(USER, sharedRequest("1"));
    assertThat(two.allowedRiskPct()).isEqualByComparingTo("0.75");
    assertThat(two.results().cut()).isFalse();
  }

  /** ADR-0138: a fixed rule was tested at one size and keeps it. */
  @Test
  void aFixedRuleKeepsItsSizeInALosingMarket() {
    losingMarket();
    PreTradeRequest rule =
        new PreTradeRequest(
            "BTCUSD",
            Direction.LONG,
            null,
            NOW.minusSeconds(10),
            new BigDecimal("3"),
            SetupQuality.UNGRADED,
            true);

    assertThat(sizedByResults().check(USER, rule).allowedRiskPct()).isEqualByComparingTo("3");
  }

  /** ADR-0149: a small loss of the AI does not shrink the trend rule's next trade. */
  @Test
  void aTrendTradeIsHeldToItsOwnLastLossNotTheAis() {
    ledger.close("-30", NOW.minus(Duration.ofHours(1))); // the AI, at 0.5%
    PreTradeVerdict first = gate.check(USER, trendRequest());
    assertThat(first.allowedRiskPct()).isEqualByComparingTo("3");
    assertThat(gate.fence(USER, trendRequest(), first.allowedRiskPct())).isEmpty();
    assertThat(gate.check(USER, sharedRequest("1")).allowedRiskPct()).isEqualByComparingTo("0.5");

    ledger.lastTrend = trendTrade("-90", "2");
    assertThat(gate.check(USER, trendRequest()).allowedRiskPct()).isEqualByComparingTo("2");

    ledger.lastTrend = trendTrade("90", "2");
    assertThat(gate.check(USER, trendRequest()).allowedRiskPct()).isEqualByComparingTo("3");
  }

  /** ADR-0149: a safety mode still halves a trend trade. */
  @Test
  void safetyModesStillShrinkATrendTrade() {
    ledger.close("200", NOW.minus(Duration.ofHours(1))); // a good day: half size

    assertThat(gate.check(USER, trendRequest()).allowedRiskPct()).isEqualByComparingTo("1.5");
  }

  /** A closed trend trade with this profit and risk. */
  private static TradeLedger.ClosedTrade trendTrade(String pnl, String riskPct) {
    return new TradeLedger.ClosedTrade(
        "XAUTUSD", NOW.minus(Duration.ofDays(2)), new BigDecimal(pnl), new BigDecimal(riskPct));
  }

  /** A trend rule's request at 3% risk. */
  private static PreTradeRequest trendRequest() {
    return new PreTradeRequest(
        "BTCUSD",
        Direction.LONG,
        null,
        NOW.minusSeconds(10),
        new BigDecimal("3"),
        SetupQuality.UNGRADED,
        true);
  }

  /** Ten losing trades in a row in the market. */
  private void losingMarket() {
    ledger.results.addAll(Collections.nCopies(10, new TradeResult(null, new BigDecimal("-0.5"))));
  }

  /** A gate that also sizes by recent results. */
  private PreTradeGate sizedByResults() {
    return new PreTradeGate(
        engine,
        ledger,
        watchdog,
        DisciplineProperties.defaults(),
        clock,
        null,
        new ResultsSizer(ledger, ResultsSizeSettings.defaults()));
  }
}
