package ai.tradepilot.analysis.judge.claude;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.judge.CodeCandidate;
import ai.tradepilot.analysis.judge.SetupRequest;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.MarketNews;
import ai.tradepilot.common.domain.UpcomingEvent;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** When a read is worth the stronger model (ADR-0045). */
class KeyMomentTest {

  private static final StrongModelSettings ON =
      new StrongModelSettings(
          true,
          "claude-fable-5-2",
          "high",
          16000,
          Duration.ofSeconds(180),
          new BigDecimal("8"),
          new BigDecimal("40"),
          new BigDecimal("0.15"),
          new BigDecimal("0.4"),
          Duration.ofMinutes(30),
          1.5);

  private final SetupRequest base = ClaudeSetupJudgeTest.request();
  private final Instant now = base.candleOpenTime().plus(Duration.ofHours(1));

  @Test
  void aQuietReadIsRoutine() {
    assertThat(KeyMoment.of(base, now, ON)).isEmpty();
  }

  @Test
  void aHighImpactEventWithinHalfAnHourIsAKeyMoment() {
    SetupRequest soon = with(events(new UpcomingEvent("US CPI", now.plusSeconds(20 * 60))), null);
    SetupRequest later = with(events(new UpcomingEvent("US CPI", now.plusSeconds(45 * 60))), null);
    SetupRequest justOut =
        with(events(new UpcomingEvent("FOMC rate decision", now.minusSeconds(10 * 60))), null);

    assertThat(KeyMoment.of(soon, now, ON)).get().asString().startsWith("news: US CPI at");
    assertThat(KeyMoment.of(later, now, ON)).isEmpty();
    assertThat(KeyMoment.of(justOut, now, ON)).get().asString().contains("FOMC");
  }

  @Test
  void aBreakoutCandidateIsAKeyMoment() {
    CodeCandidate breakout =
        new CodeCandidate(
            "SCALP", Direction.LONG, SetupType.BREAKOUT, "range break", null, null, null, null);

    assertThat(KeyMoment.of(with(null, breakout), now, ON)).contains("breakout setup");
  }

  @Test
  void aBigLastCandleIsAKeyMoment() {
    double atr = base.indicators().atr14();
    List<Candle> candles = new ArrayList<>(base.recentCandles());
    Candle last = candles.getLast();
    BigDecimal high = last.low().add(BigDecimal.valueOf(atr * 2));
    candles.set(
        candles.size() - 1,
        new Candle(
            last.symbol(),
            last.timeframe(),
            last.openTime(),
            last.open(),
            high,
            last.low(),
            high,
            last.volume()));
    SetupRequest big =
        new SetupRequest(
            base.symbol(),
            base.timeframe(),
            base.candleOpenTime(),
            base.regime(),
            base.indicators(),
            base.derivatives(),
            candles,
            base.news(),
            base.candidate(),
            base.priceAction(),
            base.brief());

    assertThat(KeyMoment.of(big, now, ON)).get().asString().startsWith("big candle: 2.0");
  }

  private static MarketNews events(UpcomingEvent event) {
    return new MarketNews(List.of(), null, List.of(event));
  }

  private SetupRequest with(MarketNews news, CodeCandidate candidate) {
    return new SetupRequest(
        base.symbol(),
        base.timeframe(),
        base.candleOpenTime(),
        base.regime(),
        base.indicators(),
        base.derivatives(),
        base.recentCandles(),
        news,
        candidate,
        base.priceAction(),
        base.brief());
  }
}
