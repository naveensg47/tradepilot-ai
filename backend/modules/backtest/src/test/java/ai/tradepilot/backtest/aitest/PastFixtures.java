package ai.tradepilot.backtest.aitest;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;

import ai.tradepilot.analysis.indicator.IndicatorCalculator;
import ai.tradepilot.analysis.indicator.IndicatorSettings;
import ai.tradepilot.analysis.levels.LevelReader;
import ai.tradepilot.analysis.priceaction.PriceActionReader;
import ai.tradepilot.analysis.regime.RegimeClassifier;
import ai.tradepilot.analysis.regime.RegimeSettings;
import ai.tradepilot.analysis.setup.Bars;
import ai.tradepilot.backtest.research.engine.CostModel;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Instrument;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.marketdata.MarketDataProperties;
import ai.tradepilot.risk.sizing.PositionSizer;
import ai.tradepilot.signal.SignalSettings;
import ai.tradepilot.signal.ailed.AiLedSettings;
import ai.tradepilot.signal.decision.CostFloor;
import ai.tradepilot.signal.decision.TargetFloor;
import ai.tradepilot.signal.levelcalls.LevelOutlookSettings;
import ai.tradepilot.signal.levels.LevelCalculator;
import ai.tradepilot.signal.priceaction.PriceActionSettings;
import ai.tradepilot.signal.stops.PullbackSettings;
import ai.tradepilot.signal.stops.StopGuardSettings;
import ai.tradepilot.signal.style.TradeTypeSettings;
import ai.tradepilot.signal.style.TradingStyleService;
import ai.tradepilot.signal.style.TradingStyleSettings;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.springframework.beans.factory.ObjectProvider;

/** A made-up gold market and the real past reader, for the tests of ADR-0137. */
public final class PastFixtures {

  public static final String GOLD = "XAUTUSD";
  public static final Instant START = Instant.parse("2026-07-01T00:00:00Z");
  public static final Instrument INSTRUMENT =
      new Instrument(
          1L, GOLD, "perpetual_futures", new BigDecimal("0.01"), new BigDecimal("0.001"), true);
  public static final CostModel NO_COSTS = new CostModel(0, 0, 0, 0);

  private PastFixtures() {}

  /** 5 minute candles of a random walk around 3600. */
  public static List<Candle> walk(int days, long seed) {
    Random random = new Random(seed);
    List<Candle> out = new ArrayList<>();
    double price = 3600;
    for (int i = 0; i < days * 288; i++) {
      double open = price;
      double close = open + random.nextGaussian() * 1.6;
      double high = Math.max(open, close) + random.nextDouble() * 1.2;
      double low = Math.min(open, close) - random.nextDouble() * 1.2;
      out.add(candle(Timeframe.M5, START.plusSeconds(i * 300L), open, high, low, close));
      price = close;
    }
    return out;
  }

  /** All candle sizes from 5 minute ones. */
  static Map<Timeframe, List<Candle>> frames(List<Candle> five) {
    Map<Timeframe, List<Candle>> out = new EnumMap<>(Timeframe.class);
    out.put(Timeframe.M5, five);
    for (Timeframe frame : List.of(Timeframe.M15, Timeframe.H1, Timeframe.H4)) {
      int size = (int) frame.duration().dividedBy(Duration.ofMinutes(5));
      List<Candle> big = new ArrayList<>();
      for (int i = 0; i + size <= five.size(); i += size) {
        List<Candle> part = five.subList(i, i + size);
        big.add(
            candle(
                frame,
                part.getFirst().openTime(),
                part.getFirst().open().doubleValue(),
                part.stream().mapToDouble(c -> c.high().doubleValue()).max().orElseThrow(),
                part.stream().mapToDouble(c -> c.low().doubleValue()).min().orElseThrow(),
                part.getLast().close().doubleValue()));
      }
      out.put(frame, big);
    }
    return out;
  }

  /** A market over the given 5 minute candles. */
  public static PastMarket market(List<Candle> five, CostModel costs) {
    Instant now = five.getLast().closeTime();
    return new PastMarket(
        INSTRUMENT,
        new PastCandles(GOLD, frames(five), now),
        Bars.of(GOLD, Timeframe.M5, five),
        costs,
        reader());
  }

  /** The real reader with default settings. */
  @SuppressWarnings("unchecked")
  static PastReader reader() {
    TradingStyleSettings styleSettings = TradingStyleSettings.defaultSettings();
    TradingStyleService styles = mock(TradingStyleService.class);
    lenient().when(styles.settings()).thenReturn(styleSettings);
    lenient().when(styles.styleOf(any())).thenReturn(TradingStyle.SCALP);
    lenient().when(styles.profileOf(any())).thenReturn(styleSettings.profile(TradingStyle.SCALP));
    ObjectProvider<CostFloor> noFloor = mock(ObjectProvider.class);
    return new PastReader(
        new IndicatorCalculator(IndicatorSettings.defaults()),
        new RegimeClassifier(RegimeSettings.defaults()),
        new PriceActionReader(),
        new LevelReader(),
        new LevelCalculator(SignalSettings.defaults()),
        new PositionSizer(),
        TargetFloor.NONE,
        noFloor,
        styles,
        new MarketDataProperties(
            true, List.of(GOLD), List.of("5m", "15m", "1h", "4h"), 90, Duration.ofSeconds(15), 2),
        new PastReader.ReadSettings(
            SignalSettings.defaults(),
            AiLedSettings.defaults(),
            PriceActionSettings.defaults(),
            new LevelOutlookSettings(true, 20, Duration.ofHours(6), 7),
            TradeTypeSettings.defaults(),
            new PullbackSettings("15m", 1.25),
            new StopGuardSettings(true, 24, 0.5, 0.1, 1.0, Map.of())));
  }

  /** One candle. */
  static Candle candle(
      Timeframe frame, Instant at, double open, double high, double low, double close) {
    return new Candle(
        GOLD, frame, at, price(open), price(high), price(low), price(close), BigDecimal.TEN);
  }

  private static BigDecimal price(double value) {
    return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP);
  }
}
