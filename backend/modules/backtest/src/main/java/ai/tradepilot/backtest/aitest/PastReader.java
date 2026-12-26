package ai.tradepilot.backtest.aitest;

import ai.tradepilot.analysis.indicator.IndicatorCalculator;
import ai.tradepilot.analysis.indicator.IndicatorSeries;
import ai.tradepilot.analysis.indicator.IndicatorSnapshot;
import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.judge.SetupRequest;
import ai.tradepilot.analysis.levels.LevelReader;
import ai.tradepilot.analysis.priceaction.PriceActionReader;
import ai.tradepilot.analysis.regime.RegimeClassifier;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.MarketNews;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.strategy.AdoptedStrategy;
import ai.tradepilot.marketdata.MarketDataProperties;
import ai.tradepilot.risk.sizing.PositionSizer;
import ai.tradepilot.signal.SignalSettings;
import ai.tradepilot.signal.adopted.StrategyCandidate;
import ai.tradepilot.signal.ailed.AiLedRead;
import ai.tradepilot.signal.ailed.AiLedSettings;
import ai.tradepilot.signal.ailed.FrameAgreement;
import ai.tradepilot.signal.ailed.MultiFrameView;
import ai.tradepilot.signal.ailed.TypedPlanCheck;
import ai.tradepilot.signal.decision.CostFloor;
import ai.tradepilot.signal.decision.Evaluation;
import ai.tradepilot.signal.decision.SetupEvaluator;
import ai.tradepilot.signal.decision.TargetFloor;
import ai.tradepilot.signal.levelcalls.LevelCallService;
import ai.tradepilot.signal.levelcalls.LevelOutlookBrief;
import ai.tradepilot.signal.levelcalls.LevelOutlookSettings;
import ai.tradepilot.signal.levels.LevelCalculator;
import ai.tradepilot.signal.priceaction.PriceActionAnalyst;
import ai.tradepilot.signal.priceaction.PriceActionSettings;
import ai.tradepilot.signal.stops.CandleStopPlacement;
import ai.tradepilot.signal.stops.PullbackSettings;
import ai.tradepilot.signal.stops.StopGuardSettings;
import ai.tradepilot.signal.stops.TradeStopFloor;
import ai.tradepilot.signal.style.TradeTypeSettings;
import ai.tradepilot.signal.style.TradeTypes;
import ai.tradepilot.signal.style.TradingStyleService;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * Rebuilds the AI's own read for a past moment and checks its plans (ADR-0137). It uses the live
 * classes and today's settings, but gives each of them {@link PastCandles} and a clock that stand
 * still at that moment. So the test measures the read the autopilot uses, not a copy that drifts
 * away from it.
 *
 * <p>Left out because it was not recorded: news and the calendar, funding and open interest, the
 * order book and other markets. Left out because it did not exist: the AI's own earlier calls and
 * waiting trades, and code's own scan of the candle.
 */
@Component
class PastReader {

  private final IndicatorCalculator indicators;
  private final RegimeClassifier regimes;
  private final PriceActionReader priceAction;
  private final LevelReader levels;
  private final LevelCalculator levelCalculator;
  private final PositionSizer sizer;
  private final TargetFloor targetFloor;
  private final ObjectProvider<CostFloor> costFloor;
  private final TradingStyleService styles;
  private final MarketDataProperties marketData;
  private final ReadSettings settings;

  /**
   * The live read's settings, grouped so the constructor stays readable.
   *
   * @param signal lookback, candles shown and sizing
   * @param aiLed the AI's own reads
   * @param priceAction the entry chart's read
   * @param levelOutlook levels ahead
   * @param tradeTypes scalp, intraday and swing
   * @param pullback room for a normal pullback
   * @param stopGuard stops kept away from wicks and round numbers
   */
  @Component
  record ReadSettings(
      SignalSettings signal,
      AiLedSettings aiLed,
      PriceActionSettings priceAction,
      LevelOutlookSettings levelOutlook,
      TradeTypeSettings tradeTypes,
      PullbackSettings pullback,
      StopGuardSettings stopGuard) {}

  /**
   * @param indicators indicator calculation
   * @param regimes market regime
   * @param priceAction chart structure
   * @param levels levels ahead and how price behaved there
   * @param levelCalculator rounding of prices
   * @param sizer position size, to refuse trades that are too small
   * @param targetFloor nearest first target worth its costs
   * @param costFloor nearest stop worth its costs
   * @param styles each market's own trading style
   * @param marketData stored candle sizes
   * @param settings the live read's settings
   */
  PastReader(
      IndicatorCalculator indicators,
      RegimeClassifier regimes,
      PriceActionReader priceAction,
      LevelReader levels,
      LevelCalculator levelCalculator,
      PositionSizer sizer,
      TargetFloor targetFloor,
      ObjectProvider<CostFloor> costFloor,
      TradingStyleService styles,
      MarketDataProperties marketData,
      ReadSettings settings) {
    this.indicators = indicators;
    this.regimes = regimes;
    this.priceAction = priceAction;
    this.levels = levels;
    this.levelCalculator = levelCalculator;
    this.sizer = sizer;
    this.targetFloor = targetFloor;
    this.costFloor = costFloor;
    this.styles = styles;
    this.marketData = marketData;
    this.settings = settings;
  }

  /** The candle size the live read happens on. */
  Timeframe base() {
    return settings.aiLed().base();
  }

  /** Every candle size a read or a check may look at. */
  List<Timeframe> frames() {
    return Stream.of(
            Stream.of(
                base(),
                Timeframe.M5,
                Timeframe.M15,
                Timeframe.H1,
                settings.priceAction().higher(),
                settings.pullback().candleSize()),
            settings.aiLed().context().stream(),
            Stream.of(TradingStyle.values()).map(s -> styles.settings().profile(s).candleSize()))
        .flatMap(s -> s)
        .distinct()
        .sorted()
        .collect(Collectors.toList());
  }

  /** Days of 15 minute candles the level facts look back. */
  int levelDays() {
    return settings.levelOutlook().habitDays();
  }

  /**
   * The read at a past candle close, as {@code DecisionPipeline} builds it for a live one.
   *
   * @param market the market
   * @param at the close
   * @return the facts, or empty when too few candles are stored
   */
  Optional<SetupRequest> read(PastMarket market, Instant at) {
    String symbol = market.symbol();
    Moment then = new Moment(market.candles().at(at), at);
    List<Candle> history =
        then.candles.findLatest(symbol, base(), at, settings.signal().lookbackBars());
    // The last candle must be the one that just closed; a gap means the moment cannot be rebuilt.
    if (history.size() < indicators.settings().minBars()
        || !history.getLast().closeTime().equals(at)) {
      return Optional.empty();
    }
    Candle closed = history.getLast();
    IndicatorSeries series = indicators.calculate(history);
    IndicatorSnapshot snapshot = series.snapshotAt(series.lastIndex());
    double atr = snapshot.atr14();
    String chart =
        Stream.of(
                new PriceActionAnalyst(priceAction, then.candles, settings.priceAction())
                    .read(symbol, history, at)
                    .map(p -> p.describe())
                    .orElse(""),
                then.aiLed.biggerCharts(symbol, at),
                then.levels.describe(symbol, at, closed.close().doubleValue()))
            .filter(s -> !s.isBlank())
            .map(String::strip)
            .collect(Collectors.joining("\n"));
    return Optional.of(
        new SetupRequest(
            symbol,
            base(),
            closed.openTime(),
            regimes.classify(series),
            snapshot,
            null,
            history.subList(
                Math.max(0, history.size() - settings.signal().recentCandles()), history.size()),
            MarketNews.none(),
            null,
            chart.isBlank() ? null : chart,
            then.brief(symbol, closed.close(), atr)));
  }

  /**
   * What live trading asks about a strategy's signal at a past candle close, as {@code
   * AdoptedStrategyRunner} builds it (ADR-0142).
   *
   * @param market the market
   * @param signal the signal
   * @param at the close it came at
   * @return the facts, or empty when too few candles are stored
   */
  Optional<SetupRequest> signal(PastMarket market, PastSignal signal, Instant at) {
    AdoptedStrategy strategy = signal.strategy();
    List<Candle> history =
        market
            .candles()
            .at(at)
            .findLatest(
                market.symbol(), strategy.timeframe(), at, settings.signal().lookbackBars());
    if (history.size() < indicators.settings().minBars()
        || !history.getLast().closeTime().equals(at)) {
      return Optional.empty();
    }
    Candle closed = history.getLast();
    IndicatorSeries series = indicators.calculate(history);
    return Optional.of(
        new SetupRequest(
            market.symbol(),
            strategy.timeframe(),
            closed.openTime(),
            regimes.classify(series),
            series.snapshotAt(series.lastIndex()),
            null,
            history.subList(
                Math.max(0, history.size() - settings.signal().recentCandles()), history.size()),
            MarketNews.none(),
            StrategyCandidate.of(
                strategy, signal.direction(), closed.close(), market.instrument().tickSize()),
            null,
            null));
  }

  /**
   * Whether live trading would take a signal after the AI's verdict.
   *
   * @param signal the signal
   * @param verdict the verdict
   * @return {@code true} when the AI agrees firmly enough
   */
  boolean agrees(PastSignal signal, SetupJudgement verdict) {
    return SetupEvaluator.veto(
            verdict, signal.direction(), styles.settings().profile(signal.strategy().style()))
        .isEmpty();
  }

  /**
   * Checks a plan as the live pipeline would have at that moment.
   *
   * @param market the market
   * @param judgement the plan
   * @param entry the entry price
   * @param at the moment of entry
   * @param atr the 5 minute range at the read
   * @return accepted or refused
   */
  Evaluation check(
      PastMarket market, SetupJudgement judgement, BigDecimal entry, Instant at, double atr) {
    return new Moment(market.candles().at(at), at)
        .plans.check(judgement, entry, market.instrument(), at, base(), atr);
  }

  /** The live read's classes, standing still at one past moment. */
  private final class Moment {
    private final PastCandles candles;
    private final Instant at;
    private final AiLedRead aiLed;
    private final TypedPlanCheck plans;
    private final LevelOutlookBrief levels;

    /**
     * @param candles what was known
     * @param at the moment
     */
    Moment(PastCandles candles, Instant at) {
      this.candles = candles;
      this.at = at;
      Clock clock = Clock.fixed(at, ZoneOffset.UTC);
      TradeStopFloor stopFloor =
          new TradeStopFloor(settings.pullback(), candles, indicators, costFloor, clock);
      aiLed =
          new AiLedRead(
              settings.aiLed(),
              () -> null,
              symbol -> "",
              new MultiFrameView(candles, priceAction, settings.aiLed()),
              null);
      aiLed.useStopFloor(stopFloor);
      SetupEvaluator evaluator =
          new SetupEvaluator(
              settings.signal(),
              levelCalculator,
              sizer,
              targetFloor,
              new CandleStopPlacement(settings.stopGuard(), candles, settings.aiLed(), clock));
      evaluator.useStopFloor(stopFloor);
      plans =
          new TypedPlanCheck(
              evaluator,
              aiLed,
              new TradeTypes(settings.tradeTypes(), styles, candles, indicators, marketData),
              new FrameAgreement(candles, priceAction));
      // No earlier level calls of its own: the live record would tell it about later days.
      levels =
          new LevelOutlookBrief(
              PastReader.this.levels,
              candles,
              new LevelCallService(
                  (symbol, since) -> List.of(), candles, settings.levelOutlook(), clock),
              settings.levelOutlook());
    }

    /** The trader's limits, as the live pipeline writes them. */
    private String brief(String symbol, BigDecimal entry, double atr) {
      if (!plans.enabled()) {
        return aiLed.brief(symbol, atr, styles.profileOf(symbol), at);
      }
      List<TradeTypes.Limits> offered = plans.offered(symbol, at, base(), atr);
      boolean scalp = offered.stream().anyMatch(l -> l.style() == TradingStyle.SCALP);
      return aiLed.brief(symbol, offered, at, entry) + (scalp ? plans.scalpCharts(symbol, at) : "");
    }
  }
}
