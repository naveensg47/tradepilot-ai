package ai.tradepilot.backtest.mapreplay;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.backtest.research.engine.CostModel;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

/** The replay of single ideas, minute by minute, checked by hand. */
class MapReplayEngineTest {

  private static final Instant T0 = Instant.parse("2026-12-14T10:00:00Z");
  private static final CostModel FREE = new CostModel(0, 0, 0, 0);
  private static final Duration TIME_STOP = Duration.ofMinutes(120);
  private static final Duration MAX_HOLD = Duration.ofHours(24);

  @Test
  void pullbackFillsAtTheTriggerThenBanksHalfAtTp1AndTheRestAtTheEntry() {
    // Long: armed at 105, buy the dip to 100, stop 98, TP1 104, TP2 108.
    ReplayIdea idea = idea(Direction.LONG, 100, 98, 104, 108, "WAITING_LIVE", 60);
    List<Candle> candles =
        candles(
            c(105, 105, 101, 102), // no trigger
            c(102, 102, 99.5, 100), // falls through 100: entry at 100
            c(100, 104.5, 100, 104), // TP1
            c(104, 104, 99.9, 100)); // back to the entry: the rest out at break-even

    ReplayResult r = replay(idea, candles, ReplayWindow.TO_EXPIRY, FREE);

    assertThat(r.outcome()).isEqualTo(ReplayOutcome.WIN);
    assertThat(r.entry()).isEqualTo(100.0);
    assertThat(r.entryAt()).isEqualTo(T0.plusSeconds(60));
    // Risk 2 points. TP1 rule: +4 = 2 R. Plan rule: half +4, half 0 = +2 = 1 R.
    assertThat(r.tp1R()).isEqualTo(2.0);
    assertThat(r.planR()).isEqualTo(1.0);
    assertThat(r.planPoints()).isEqualTo(2.0);
    assertThat(r.exitAt()).isEqualTo(T0.plusSeconds(180));
  }

  @Test
  void costsAreChargedOnEveryFill() {
    ReplayIdea idea = idea(Direction.LONG, 100, 98, 104, 104, "FIRED", 60);
    List<Candle> candles =
        candles(c(105, 105, 101, 102), c(102, 102, 99.5, 100), c(100, 105, 100, 105));
    // 1% taker, 0.5% maker, no tax, 0.1 points slippage.
    CostModel costs = new CostModel(0.005, 0.01, 0, 0.1);

    ReplayResult r = replay(idea, candles, ReplayWindow.TO_EXPIRY, costs);

    // Entry: 1.0 fee + 0.1 slippage; exit at TP1 104 as maker: 0.52 fee. +4 - 1.62 = 2.38.
    assertThat(r.tp1Points()).isEqualTo(2.38);
    assertThat(r.tp1R()).isEqualTo(1.19);
  }

  @Test
  void ideaWhoseStopTradesBeforeItsTriggerIsDropped() {
    // Long breakout: armed at 105, buy above 110, stop 100 (safe side at arming).
    ReplayIdea idea = idea(Direction.LONG, 110, 100, 116, 120, "EXPIRED", 60);
    List<Candle> candles = candles(c(105, 106, 99, 100), c(100, 112, 100, 111));

    ReplayResult r = replay(idea, candles, ReplayWindow.TO_EXPIRY, FREE);

    assertThat(r.outcome()).isEqualTo(ReplayOutcome.STOPPED_FIRST);
  }

  @Test
  void breakoutArmedPastItsStopWaitsForTheTrigger() {
    // Short breakout (ADR-0053's case): armed at 3673, sell below 3654, stop 3664.
    ReplayIdea idea = idea(Direction.SHORT, 3654, 3664, 3644, 3640, "FIRED", 60);
    List<Candle> candles =
        candles(c(3673, 3674, 3660, 3661), c(3661, 3661, 3653, 3655), c(3655, 3655, 3639, 3640));

    ReplayResult r = replay(idea, candles, ReplayWindow.TO_EXPIRY, FREE);

    assertThat(r.entry()).isEqualTo(3654.0);
    assertThat(r.tp1R()).isEqualTo(1.0);
  }

  @Test
  void gapPastTheChaseLimitIsDropped() {
    // Long breakout above 110, TP1 116: a third of the way is 112. The next minute opens at 113.
    ReplayIdea idea = idea(Direction.LONG, 110, 100, 116, 120, "EXPIRED", 60);
    List<Candle> candles = candles(c(105, 106, 104, 105), c(113, 114, 112, 113));

    ReplayResult r = replay(idea, candles, ReplayWindow.TO_EXPIRY, FREE);

    assertThat(r.outcome()).isEqualTo(ReplayOutcome.CHASED);
  }

  @Test
  void asLivedStopsWatchingWhenANewerReadReplacedTheIdea() {
    // Replaced after two minutes; the trigger trades in minute three.
    ReplayIdea idea =
        new ReplayIdea(
            7,
            "XAUTUSD",
            Direction.LONG,
            "TREND_PULLBACK",
            4,
            100,
            98,
            104,
            108,
            0,
            1,
            T0.minusSeconds(30),
            T0.plusSeconds(3600),
            "REPLACED",
            T0.plusSeconds(120),
            false);
    List<Candle> candles =
        candles(
            c(105, 105, 103, 104),
            c(104, 104, 102, 103),
            c(103, 103, 99, 100),
            c(100, 109, 100, 108));

    assertThat(replay(idea, candles, ReplayWindow.AS_LIVED, FREE).outcome())
        .isEqualTo(ReplayOutcome.NOT_TRIGGERED);
    assertThat(replay(idea, candles, ReplayWindow.TO_EXPIRY, FREE).outcome())
        .isEqualTo(ReplayOutcome.WIN);
  }

  @Test
  void tradeWithoutTp1ClosesAtTheTimeStop() {
    ReplayIdea idea = idea(Direction.LONG, 100, 98, 104, 108, "FIRED", 600);
    List<Candle> list = new ArrayList<>();
    list.add(c(101, 101, 99.9, 100)); // entry at 100 in minute 0
    for (int i = 1; i < 130; i++) {
      list.add(c(100.5, 101, 100, 100.5));
    }
    ReplayResult r =
        replay(idea, candles(list.toArray(Candle[]::new)), ReplayWindow.TO_EXPIRY, FREE);

    assertThat(r.outcome()).isEqualTo(ReplayOutcome.WIN);
    assertThat(r.tp1Points()).isEqualTo(0.5);
    assertThat(r.exitAt()).isEqualTo(T0.plus(Duration.ofMinutes(120)));
  }

  @Test
  void tradeStillOpenWhenTheCandlesRunOut() {
    ReplayIdea idea = idea(Direction.LONG, 100, 98, 104, 108, "FIRED", 60);
    List<Candle> candles = candles(c(101, 101, 99.9, 100), c(100, 101, 100, 101));

    assertThat(replay(idea, candles, ReplayWindow.TO_EXPIRY, FREE).outcome())
        .isEqualTo(ReplayOutcome.STILL_OPEN);
  }

  @Test
  void noCandlesMeansNoData() {
    ReplayIdea idea = idea(Direction.LONG, 100, 98, 104, 108, "FIRED", 60);

    assertThat(replay(idea, List.of(), ReplayWindow.AS_LIVED, FREE).outcome())
        .isEqualTo(ReplayOutcome.NO_DATA);
  }

  /** An idea armed 30 s before {@link #T0}, valid {@code minutes}. */
  private static ReplayIdea idea(
      Direction direction,
      double trigger,
      double stop,
      double target1,
      double target2,
      String status,
      int minutes) {
    return new ReplayIdea(
        1,
        "XAUTUSD",
        direction,
        "TREND_PULLBACK",
        4,
        trigger,
        stop,
        target1,
        target2,
        0,
        1,
        T0.minusSeconds(30),
        T0.plusSeconds(60L * minutes),
        status,
        null,
        false);
  }

  private static ReplayResult replay(
      ReplayIdea idea, List<Candle> candles, ReplayWindow window, CostModel costs) {
    return MapReplayEngine.replay(idea, candles, window, costs, TIME_STOP, MAX_HOLD);
  }

  /** Consecutive 1-minute candles from {@link #T0}. */
  private static List<Candle> candles(Candle... parts) {
    List<Candle> out = new ArrayList<>();
    for (int i = 0; i < parts.length; i++) {
      Candle p = parts[i];
      out.add(
          new Candle(
              "XAUTUSD",
              Timeframe.M1,
              T0.plusSeconds(60L * i),
              p.open(),
              p.high(),
              p.low(),
              p.close(),
              BigDecimal.ONE));
    }
    return out;
  }

  /** A candle shape; its time is set by {@link #candles}. */
  private static Candle c(double open, double high, double low, double close) {
    return new Candle(
        "XAUTUSD",
        Timeframe.M1,
        T0,
        BigDecimal.valueOf(open),
        BigDecimal.valueOf(high),
        BigDecimal.valueOf(low),
        BigDecimal.valueOf(close),
        BigDecimal.ONE);
  }
}
