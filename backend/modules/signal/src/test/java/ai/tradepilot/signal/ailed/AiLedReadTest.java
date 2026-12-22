package ai.tradepilot.signal.ailed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.analysis.judge.claude.AiBudgetStatus;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.signal.afternews.AfterNews;
import ai.tradepilot.signal.afternews.AfterNewsSetup;
import ai.tradepilot.signal.openingbell.OpeningBell;
import ai.tradepilot.signal.openingbell.OpeningBellSetup;
import ai.tradepilot.signal.style.StyleProfile;
import ai.tradepilot.signal.style.TradeTypes;
import ai.tradepilot.signal.style.TradingStyleSettings;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** When the AI reads the market itself, and the limits it is told (ADR-0037). */
class AiLedReadTest {

  private static final Instant QUARTER = Instant.parse("2026-12-11T14:15:00Z");
  private static final Instant QUIET = Instant.parse("2026-12-11T20:15:00Z");
  private static final StyleProfile SCALP =
      new StyleProfile(
          "5m",
          3,
          new BigDecimal("1.2"),
          new BigDecimal("0.2"),
          new BigDecimal("0.75"),
          new BigDecimal("2.5"),
          Map.of("XAUTUSD", BigDecimal.TEN));

  @Test
  void readsEveryFiveMinutesInTheNewYorkOpen() {
    AiLedRead read = new AiLedRead(AiLedSettings.defaults(), () -> spent("1"));

    // 14:15 and 14:20 UTC on a Thursday in December are 09:15 and 09:20 in New York.
    assertThat(read.inFastWindow(QUARTER)).isTrue();
    assertThat(read.notNow("XAUTUSD", QUARTER)).isEmpty();
    assertThat(read.notNow("XAUTUSD", QUARTER.plusSeconds(300))).isEmpty();
    assertThat(read.notNow("BTCUSD", QUARTER)).get().asString().contains("off for BTCUSD");
  }

  @Test
  void readsEveryThirtyMinutesInQuietHoursUnlessACandleIsBig() {
    AiLedRead read = new AiLedRead(AiLedSettings.defaults(), () -> spent("1"));

    assertThat(read.inFastWindow(QUIET)).isFalse();
    assertThat(read.notNow("XAUTUSD", QUIET)).get().asString().contains("every 30 minutes");
    assertThat(read.notNow("XAUTUSD", QUIET.plusSeconds(900))).isEmpty();
    assertThat(read.notNow("XAUTUSD", QUIET, 13, 8))
        .as("a 13-point candle on an 8-point day")
        .isEmpty();
  }

  @Test
  void anOpeningBellSetupReadsAtOnceAndLeadsTheBrief() {
    OpeningBell bell = mock(OpeningBell.class);
    Instant close = QUIET.plusSeconds(300);
    when(bell.at("XAUTUSD", close)).thenReturn(Optional.of(mock(OpeningBellSetup.class)));
    when(bell.describe("XAUTUSD", close)).thenReturn("Opening bell (London open): ...\n");
    AiLedRead read =
        new AiLedRead(AiLedSettings.defaults(), () -> spent("1"), s -> "", null, null, bell);

    assertThat(read.notNow("XAUTUSD", close)).isEmpty();
    assertThat(read.notNow("XAUTUSD", close.plusSeconds(300))).isPresent();
    assertThat(read.brief("XAUTUSD", 8, SCALP, close)).startsWith("Opening bell (London open)");
  }

  @Test
  void anAfterNewsSetupReadsAtOnceWithItsBlockInTheBrief() {
    AfterNews news = mock(AfterNews.class);
    Instant close = QUIET.plusSeconds(300);
    when(news.at("XAUTUSD", close)).thenReturn(Optional.of(mock(AfterNewsSetup.class)));
    when(news.describe("XAUTUSD", close)).thenReturn("After the news (US CPI): ...\n");
    AiLedRead read =
        new AiLedRead(AiLedSettings.defaults(), () -> spent("1"), s -> "", null, null, null, news);

    assertThat(read.notNow("XAUTUSD", close)).isEmpty();
    assertThat(read.notNow("XAUTUSD", close.plusSeconds(300))).isPresent();
    assertThat(read.brief("XAUTUSD", 8, SCALP, close)).startsWith("After the news (US CPI)");
  }

  @Test
  void leavesTheRestOfTheBudgetForCodeSetups() {
    AiLedRead read = new AiLedRead(AiLedSettings.defaults(), () -> spent("4.6"));

    assertThat(read.notNow("XAUTUSD", QUARTER)).get().asString().contains("budget");
  }

  @Test
  void countsTheMarketOpensStillAheadOnTheBudgetDay() {
    AiLedRead read = new AiLedRead(AiLedSettings.defaults(), () -> spent("0"));

    // Thursday 10 Dec 2026: London opens 07:00 UTC, New York 13:00 UTC.
    assertThat(read.windowsAheadToday(Instant.parse("2026-12-10T05:00:00Z"))).isEqualTo(2);
    assertThat(read.windowsAheadToday(Instant.parse("2026-12-10T10:00:00Z"))).isEqualTo(1);
    assertThat(read.windowsAheadToday(QUIET)).isZero();
    assertThat(read.windowsAheadToday(Instant.parse("2026-12-12T05:00:00Z")))
        .as("Saturday")
        .isZero();
  }

  @Test
  void quietReadsKeepADollarForEachMarketOpenAhead() {
    Instant early = Instant.parse("2026-12-10T05:00:00Z");

    // $4.50 for own reads, $2 kept for the two opens ahead: quiet reads stop at $2.50.
    assertThat(new AiLedRead(AiLedSettings.defaults(), () -> spent("2.4")).notNow("XAUTUSD", early))
        .isEmpty();
    assertThat(new AiLedRead(AiLedSettings.defaults(), () -> spent("2.6")).notNow("XAUTUSD", early))
        .get()
        .asString()
        .contains("kept for the market opens");
    assertThat(
            new AiLedRead(AiLedSettings.defaults(), () -> spent("2.6"))
                .notNow("XAUTUSD", early, 13, 8))
        .as("a big candle is still read")
        .isEmpty();
    assertThat(
            new AiLedRead(AiLedSettings.defaults(), () -> spent("2.6")).notNow("XAUTUSD", QUARTER))
        .as("inside the New York open the whole share is there")
        .isEmpty();
  }

  @Test
  void bitcoinIsReadHourlyOutsideTheFastWindows() {
    AiLedSettings d = AiLedSettings.defaults();
    AiLedSettings both =
        new AiLedSettings(
            true,
            java.util.List.of("XAUTUSD", "BTCUSD"),
            d.every(),
            d.fastEvery(),
            d.fastWindows(),
            d.bigCandleAtr(),
            d.baseTimeframe(),
            d.contextTimeframes(),
            d.budgetShare(),
            d.minFirstTargetPoints(),
            d.costPoints(),
            d.tp1CostMultiple(),
            Map.of("BTCUSD", java.time.Duration.ofHours(1)),
            d.openReserveDollars());
    AiLedRead read = new AiLedRead(both, () -> spent("1"));

    assertThat(read.notNow("XAUTUSD", QUARTER)).isEmpty();
    assertThat(read.notNow("BTCUSD", QUARTER)).get().asString().contains("every 60 minutes");
    assertThat(read.notNow("BTCUSD", Instant.parse("2026-12-11T14:00:00Z"))).isEmpty();
  }

  @Test
  void offMeansNeverAsked() {
    AiLedRead read = new AiLedRead(AiLedSettings.off(), () -> spent("0"));

    assertThat(read.notNow("XAUTUSD", QUARTER)).isPresent();
  }

  @Test
  void briefGivesTheStopRangeFirstTargetAndCosts() {
    AiLedRead read = new AiLedRead(AiLedSettings.defaults(), () -> spent("0"));

    String brief = read.brief("XAUTUSD", 8, SCALP);

    assertThat(brief)
        .contains("stop between 6 and 20 points")
        .contains("TP1 at least 6 points")
        .contains("at least 1.2x the risk")
        .contains("about 3 points per round trip");
  }

  @Test
  void typedBriefGivesEachTradeTypeItsOwnStopRange() {
    AiLedRead read = new AiLedRead(AiLedSettings.defaults(), () -> spent("0"));
    TradingStyleSettings styles = TradingStyleSettings.defaultSettings();

    String brief =
        read.brief(
            "XAUTUSD",
            List.of(
                new TradeTypes.Limits(
                    TradingStyle.SCALP, styles.profile(TradingStyle.SCALP), Timeframe.M5, 3),
                new TradeTypes.Limits(
                    TradingStyle.INTRADAY, styles.profile(TradingStyle.INTRADAY), Timeframe.M15, 6),
                new TradeTypes.Limits(
                    TradingStyle.SWING, styles.profile(TradingStyle.SWING), Timeframe.H1, 14)),
            null);

    assertThat(brief)
        .contains("set tradeType on every trade")
        .contains("SCALP on 5m candles (normal range about 3 points): stop between 2.25 and 7.5")
        .contains("INTRADAY on 15m candles (normal range about 6 points): stop between 6 and 15")
        .contains("SWING on 1h candles (normal range about 14 points): stop between 14 and 42")
        .contains("TP1 at least 6 points")
        .contains("about 3 points per round trip")
        .doesNotContain("- stop between");
  }

  /** A $5 budget with some spent. */
  private static AiBudgetStatus spent(String dollars) {
    return new AiBudgetStatus(
        BigDecimal.valueOf(5), new BigDecimal(dollars), 10, new BigDecimal("0.04"));
  }

  @Test
  void exhaustedBudgetStillBlocksAnOpeningRead() {
    var bell = mock(OpeningBell.class);
    Instant close = QUIET.plusSeconds(300);
    when(bell.at("XAUTUSD", close)).thenReturn(Optional.of(mock(OpeningBellSetup.class)));
    var read = new AiLedRead(AiLedSettings.defaults(), () -> spent("5"), s -> "", null, null, bell);
    assertThat(read.notNow("XAUTUSD", close)).isPresent();
  }

  @Test
  void theBriefRaisesTightStopsToTheFloor() {
    AiLedRead read = new AiLedRead(AiLedSettings.defaults(), () -> spent("1"));
    read.useStopFloor((symbol, entry) -> new BigDecimal("190"));
    var styles = ai.tradepilot.signal.style.TradingStyleSettings.defaultSettings();
    var scalp = ai.tradepilot.common.domain.TradingStyle.SCALP;
    var intraday = ai.tradepilot.common.domain.TradingStyle.INTRADAY;
    var limits =
        java.util.List.of(
            new ai.tradepilot.signal.style.TradeTypes.Limits(
                scalp, styles.profile(scalp), ai.tradepilot.common.domain.Timeframe.M5, 60),
            new ai.tradepilot.signal.style.TradeTypes.Limits(
                intraday,
                styles.profile(intraday),
                ai.tradepilot.common.domain.Timeframe.M15,
                150));

    String brief = read.brief("BTCUSD", limits, null, new BigDecimal("44600"));

    assertThat(brief)
        .contains("SCALP on 5m candles: stop 190 points")
        .contains("stop between 190 and 375 points");
  }
}
