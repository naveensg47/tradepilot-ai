package ai.tradepilot.signal.secondlook;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import ai.tradepilot.analysis.judge.AiCallInfo;
import ai.tradepilot.analysis.judge.ReadyTrade;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.analysis.secondlook.SecondLookAnswer;
import ai.tradepilot.analysis.secondlook.SecondLookJudge;
import ai.tradepilot.analysis.secondlook.SecondLookVerdict;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.CandleFeed;
import ai.tradepilot.marketdata.live.RealMarketPrices;
import ai.tradepilot.signal.ailed.ArmedTrade;
import ai.tradepilot.signal.ailed.EntrySecondLook.Look;
import ai.tradepilot.signal.decision.TradeSignal;
import ai.tradepilot.signal.levels.TradeLevels;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.ObjectProvider;

/** The second look before entering, how it is followed and what the page adds up (ADR-0134). */
class SecondLookTest {

  private static final Instant AT = Instant.parse("2026-12-25T10:00:30Z");
  private static final Instant NEXT_MINUTE = Instant.parse("2026-12-25T10:01:00Z");
  private static final Duration DAY = Duration.ofHours(24);
  private static final AiCallInfo CALL = new AiCallInfo("claude-opus-5-5", 3000, 200, 3500);

  private final SecondLookFacts facts = mock(SecondLookFacts.class);
  private final SecondLookJudge judge = mock(SecondLookJudge.class);
  private final SecondLookRepository looks = mock(SecondLookRepository.class);
  private final RealMarketPrices prices = mock(RealMarketPrices.class);

  @Test
  void theVerdictIsPassedOnAndStoredWithThePlan() {
    when(facts.write(any(), any(), any(), any(), any())).thenReturn("facts");
    when(prices.fresh("XAUTUSD")).thenReturn(Optional.of(new BigDecimal("3599")));
    when(judge.look("facts"))
        .thenReturn(
            new SecondLookAnswer(
                SecondLookVerdict.SKIP, "Support broke.", CALL, new BigDecimal("0.016")));

    Look look = service(true, Duration.ofSeconds(5)).look(trade(), null, plan(), price());

    assertThat(look).isEqualTo(new Look(true, "Support broke.", new BigDecimal("3599")));
    ArgumentCaptor<SecondLook> stored = ArgumentCaptor.forClass(SecondLook.class);
    verify(looks).save(stored.capture());
    assertThat(stored.getValue().readyTradeId()).isEqualTo(7);
    assertThat(stored.getValue().target1()).isEqualByComparingTo("3610");
    assertThat(stored.getValue().inputTokens()).isEqualTo(3000);
    assertThat(stored.getValue().outcome()).isNull();
  }

  @Test
  void aSlowAnswerEntersAsPlanned() {
    when(facts.write(any(), any(), any(), any(), any()))
        .thenAnswer(inv -> {
          Thread.sleep(20_000);
          return "late";
        });

    long started = System.nanoTime();
    Look look = service(true, Duration.ofSeconds(1)).look(trade(), null, plan(), price());

    assertThat(Duration.ofNanos(System.nanoTime() - started)).isLessThan(Duration.ofSeconds(5));
    assertThat(look.skip()).isFalse();
    assertThat(look.note()).contains("longer than 1 seconds");
    verifyNoInteractions(judge);
  }

  @Test
  void aFailureAnywhereEntersAsPlanned() {
    when(facts.write(any(), any(), any(), any(), any())).thenThrow(new IllegalStateException("x"));
    doThrow(new IllegalStateException("database down")).when(looks).save(any());

    assertThat(service(true, Duration.ofSeconds(5)).look(trade(), null, plan(), price()).skip())
        .isFalse();
  }

  @Test
  void switchedOffNobodyLooks() {
    assertThat(service(false, Duration.ofSeconds(5)).look(trade(), null, plan(), price()))
        .isEqualTo(Look.NOT_TAKEN);
    verifyNoInteractions(judge, looks);
  }

  @Test
  void theFirstOfTargetAndStopDecides() {
    SecondLook buy = look(1, Direction.LONG, SecondLookVerdict.SKIP, null, null);

    // The minute of the entry is partly older than the entry, so its low does not count.
    var target = score(buy, bar(AT.minusSeconds(30), 3601, 3590), bar(NEXT_MINUTE, 3611, 3600));
    var stop =
        score(buy, bar(NEXT_MINUTE, 3605, 3598), bar(NEXT_MINUTE.plusSeconds(60), 3602, 3594));
    var both = score(buy, bar(NEXT_MINUTE, 3612, 3593));
    var open = score(buy, bar(NEXT_MINUTE, 3605, 3598));

    assertThat(target.orElseThrow().outcome()).isEqualTo(SecondLookOutcome.TARGET);
    assertThat(target.orElseThrow().points()).isEqualByComparingTo("10");
    assertThat(stop.orElseThrow().outcome()).isEqualTo(SecondLookOutcome.STOP);
    assertThat(stop.orElseThrow().points()).isEqualByComparingTo("-6");
    assertThat(both.orElseThrow().outcome()).isEqualTo(SecondLookOutcome.STOP);
    assertThat(open).isEmpty();
  }

  @Test
  void aSellIsMirroredAndTimeRunsOutAtTheLastPrice() {
    SecondLook sell =
        new SecondLook(
            2L,
            2,
            "XAUTUSD",
            Direction.SHORT,
            AT,
            d(3600),
            d(3606),
            d(3590),
            SecondLookVerdict.ENTER,
            "ok",
            3000,
            null,
            "v",
            null,
            0,
            0,
            BigDecimal.ZERO,
            null,
            null,
            null);

    var won = score(sell, bar(NEXT_MINUTE, 3601, 3590));
    var lost = score(sell, bar(NEXT_MINUTE, 3606, 3599));
    var ranOut = score(sell, bar(NEXT_MINUTE, 3602, 3596), bar(AT.plus(DAY), 3700, 3500));

    assertThat(won.orElseThrow().points()).isEqualByComparingTo("10");
    assertThat(lost.orElseThrow().points()).isEqualByComparingTo("-6");
    assertThat(ranOut.orElseThrow().outcome()).isEqualTo(SecondLookOutcome.RAN_OUT);
    assertThat(ranOut.orElseThrow().points()).isEqualByComparingTo("4");
  }

  @Test
  void theFollowerSettlesFromFreshCandlesAndOneFailureDoesNotStopTheRest() {
    CandleFeed feed = mock(CandleFeed.class);
    SecondLook broken = look(1, Direction.LONG, SecondLookVerdict.SKIP, null, null);
    SecondLook fine = look(2, Direction.LONG, SecondLookVerdict.SKIP, null, null);
    when(looks.findOpen()).thenReturn(List.of(broken, fine));
    when(feed.candles(eq("XAUTUSD"), eq(Timeframe.M1), any(), any()))
        .thenThrow(new IllegalStateException("offline"))
        .thenReturn(List.of(bar(NEXT_MINUTE, 3611, 3600)));

    new SecondLookFollower(
            looks, feed, settings(true, Duration.ofSeconds(5)), clock(AT.plusSeconds(600)))
        .run();

    verify(looks, never()).settle(eq(1L), any());
    verify(looks).settle(eq(2L), any());
  }

  @Test
  void theReportComparesSkippedWithEnteredAfterCosts() {
    List<SecondLook> all =
        List.of(
            look(1, Direction.LONG, SecondLookVerdict.SKIP, SecondLookOutcome.STOP, d(-6)),
            look(2, Direction.LONG, SecondLookVerdict.SKIP, SecondLookOutcome.TARGET, d(10)),
            look(3, Direction.LONG, SecondLookVerdict.SKIP, null, null),
            look(4, Direction.LONG, SecondLookVerdict.ENTER, SecondLookOutcome.TARGET, d(10)),
            look(5, Direction.LONG, SecondLookVerdict.NO_ANSWER, SecondLookOutcome.STOP, d(-6)));

    SecondLookReport report = SecondLookReport.of(all, AT, 30, symbol -> d(3));

    SecondLookReport.Market gold = report.markets().getFirst();
    assertThat(gold.skipped()).isEqualTo(new SecondLookReport.Group(3, 1, 1, 0, d(-2)));
    assertThat(gold.entered()).isEqualTo(new SecondLookReport.Group(1, 1, 0, 0, d(7)));
    assertThat(gold.unanswered()).isEqualTo(1);
    assertThat(gold.averageWaitMillis()).isEqualTo(3000);
    assertThat(report.skipped()).extracting(SecondLook::id).containsExactly(1L, 2L, 3L);
    verify(looks, never()).settle(anyLong(), any());
  }

  private Optional<SecondLookScorer.Result> score(SecondLook look, Candle... candles) {
    return SecondLookScorer.score(look, new ArrayList<>(List.of(candles)), DAY);
  }

  @SuppressWarnings("unchecked")
  private SecondLookService service(boolean on, Duration wait) {
    ObjectProvider<RealMarketPrices> live = mock(ObjectProvider.class);
    when(live.getIfAvailable()).thenReturn(prices);
    return new SecondLookService(settings(on, wait), facts, judge, looks, live, clock(AT));
  }

  private static SecondLookSettings settings(boolean on, Duration wait) {
    return new SecondLookSettings(on, wait, DAY);
  }

  private static Clock clock(Instant at) {
    return Clock.fixed(at, ZoneOffset.UTC);
  }

  /** A gold buy waiting at 3600. */
  private static ArmedTrade trade() {
    ReadyTrade idea =
        new ReadyTrade(
            Direction.LONG, SetupType.BREAK_RETEST, 4, 3600, 3594, 3610, 0, 0, 45, "Retest.");
    return new ArmedTrade(
        7L, "XAUTUSD", 1, idea, 4, 5, 3605, AT.minusSeconds(900), AT.plusSeconds(900));
  }

  /** The prices that passed the checks. */
  private static TradeSignal plan() {
    return new TradeSignal(
        Direction.LONG,
        SetupType.BREAK_RETEST,
        4,
        new TradeLevels(d(3600), d(3594), d(3610), null, null, d(6), d(2), null),
        null,
        BigDecimal.TEN,
        null,
        null,
        null,
        null);
  }

  private static BigDecimal price() {
    return d(3600);
  }

  /** A gold look at 3600, stop 3594, first target 3610. */
  private static SecondLook look(
      long id,
      Direction side,
      SecondLookVerdict verdict,
      SecondLookOutcome outcome,
      BigDecimal points) {
    return new SecondLook(
        id,
        id,
        "XAUTUSD",
        side,
        AT,
        d(3600),
        d(3594),
        d(3610),
        verdict,
        "why",
        3000,
        null,
        "v",
        null,
        0,
        0,
        BigDecimal.ZERO,
        outcome,
        points,
        outcome == null ? null : AT);
  }

  private static Candle bar(Instant open, double high, double low) {
    BigDecimal mid = high >= 3600 && low <= 3600 ? d(3600) : d(low);
    return new Candle("XAUTUSD", Timeframe.M1, open, mid, d(high), d(low), d(low), BigDecimal.ONE);
  }

  private static BigDecimal d(double value) {
    return BigDecimal.valueOf(value).stripTrailingZeros();
  }
}
