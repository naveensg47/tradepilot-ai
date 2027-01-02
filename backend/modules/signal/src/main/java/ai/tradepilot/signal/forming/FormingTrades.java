package ai.tradepilot.signal.forming;

import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.strategy.AdoptedStrategies;
import ai.tradepilot.common.strategy.StrategyInForce;
import ai.tradepilot.common.strategy.StrategyNickname;
import ai.tradepilot.marketdata.CandleRepository;
import ai.tradepilot.marketdata.InstrumentCatalog;
import ai.tradepilot.signal.SignalSettings;
import ai.tradepilot.signal.adopted.StrategyProbe;
import ai.tradepilot.signal.basis.StrategyName;
import ai.tradepilot.signal.decision.SetupEvaluator;
import ai.tradepilot.signal.levels.TradeLevels;
import ai.tradepilot.signal.multiday.MultiDayBreakouts;
import ai.tradepilot.signal.pipeline.MarketHours;
import ai.tradepilot.signal.style.TradeTypeSettings;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/**
 * Works out which trades are forming now (ADR-0210): the trend rule's and every adopted strategy's
 * next start price, stop and target, the nearest first. The strategies are asked with the candle
 * that is still open, so the answer changes as the market moves. It only looks: the trades
 * themselves still start at a candle's close, in the strategies' own code.
 */
@Service
public class FormingTrades {

  private static final Logger log = LoggerFactory.getLogger(FormingTrades.class);

  /** One answer serves every open page for this long. */
  private static final Duration KEEP = Duration.ofSeconds(20);

  /** A newest price older than this means the feed stands still, so nothing is worked out. */
  private static final Duration FRESH = Duration.ofMinutes(5);

  private final MultiDayBreakouts multiDay;
  private final AdoptedStrategies adopted;
  private final StrategyProbe probe;
  private final CandleRepository candles;
  private final InstrumentCatalog instruments;
  private final MarketHours hours;
  private final TradeTypeSettings tradeTypes;
  private final SignalSettings settings;
  private final Clock clock;

  private View last;

  /**
   * @param multiDay the trend rule
   * @param adopted the strategies in use
   * @param probe finds the price at which a strategy signals
   * @param candles stored candles
   * @param instruments contract specifications
   * @param hours when a market's trading pauses
   * @param tradeTypes trade types a market does not take; absent in small test setups
   * @param settings how much history a strategy reads
   * @param clock time source
   */
  public FormingTrades(
      MultiDayBreakouts multiDay,
      AdoptedStrategies adopted,
      StrategyProbe probe,
      CandleRepository candles,
      InstrumentCatalog instruments,
      MarketHours hours,
      ObjectProvider<TradeTypeSettings> tradeTypes,
      SignalSettings settings,
      Clock clock) {
    this.multiDay = multiDay;
    this.adopted = adopted;
    this.probe = probe;
    this.candles = candles;
    this.instruments = instruments;
    this.hours = hours;
    this.tradeTypes = tradeTypes.getIfAvailable(TradeTypeSettings::defaults);
    this.settings = settings;
    this.clock = clock;
  }

  /**
   * The answer of one moment.
   *
   * @param at when it was worked out
   * @param watched strategies that are watching a market now, near a trade or not
   * @param trades the trades within reach, nearest first
   */
  public record View(Instant at, int watched, List<FormingTrade> trades) {

    /** Copies the list. */
    public View {
      trades = List.copyOf(trades);
    }
  }

  /**
   * What is forming now.
   *
   * @return the trades within reach, at most 20 seconds old
   */
  public synchronized View now() {
    Instant now = clock.instant();
    if (last == null || !now.isBefore(last.at().plus(KEEP))) {
      last = look(now);
    }
    return last;
  }

  /** Asks every strategy of every market. */
  private View look(Instant now) {
    List<FormingTrade> found = new ArrayList<>();
    int watched = 0;
    for (String symbol : multiDay.symbols()) {
      try {
        Optional<BigDecimal> price = priceNow(symbol, now);
        if (price.isEmpty()) {
          continue;
        }
        boolean closed = hours.closedReason(symbol, now).isPresent();
        if (multiDay.enabled() && (!closed || multiDay.startsInPauses(symbol))) {
          watched++;
          trend(symbol, price.get(), now).ifPresent(found::add);
        }
        for (TradingStyle style : closed ? new TradingStyle[0] : TradingStyle.values()) {
          Optional<StrategyInForce> strategy = adopted.forSignals(symbol, style);
          if (strategy.isPresent() && tradeTypes.closedReason(symbol, style).isEmpty()) {
            watched++;
            adopted(symbol, style, strategy.get(), price.get(), now).ifPresent(found::add);
          }
        }
      } catch (RuntimeException e) {
        log.warn("Could not work out what is forming on {}: {}", symbol, e.toString());
      }
    }
    found.sort(Comparator.comparing(FormingTrades::distance));
    return new View(now, watched, found);
  }

  /** The close of the newest 1 minute candle, unless it is old. */
  private Optional<BigDecimal> priceNow(String symbol, Instant now) {
    return candles.findLatest(symbol, Timeframe.M1, now, 1).stream()
        .filter(c -> c.closeTime().isAfter(now.minus(FRESH)))
        .map(Candle::close)
        .findFirst();
  }

  /** The trend rule's nearer start. */
  private Optional<FormingTrade> trend(String symbol, BigDecimal price, Instant now) {
    return multiDay
        .plans(symbol)
        .map(p -> {
          boolean buy =
              p.buy().entry().subtract(price).compareTo(price.subtract(p.sell().entry())) <= 0;
          return trade(
              symbol,
              StrategyName.of(SetupType.MULTI_DAY_BREAKOUT).name(),
              null,
              TradingStyle.SWING,
              Timeframe.H1,
              buy ? Direction.LONG : Direction.SHORT,
              price,
              buy ? p.buy() : p.sell(),
              false,
              now);
        });
  }

  /** An adopted strategy's nearest signal. */
  private Optional<FormingTrade> adopted(
      String symbol, TradingStyle style, StrategyInForce strategy, BigDecimal price, Instant now) {
    Timeframe frame = strategy.timeframe();
    Instant open = frame.floor(now);
    List<Candle> history = candles.findLatest(symbol, frame, open, settings.lookbackBars());
    if (history.isEmpty() || !history.getLast().closeTime().equals(open)) {
      // The candle before the running one is missing, so the rule would read the wrong chart.
      return Optional.empty();
    }
    BigDecimal tick = instruments.get(symbol).tickSize();
    return probe
        .nearest(
            strategy, history, running(symbol, frame, open, history.getLast(), price, now), tick)
        .map(n ->
            trade(
                symbol,
                StrategyNickname.of(n.strategy()),
                StrategyName.of(n.strategy().family()).name(),
                style,
                frame,
                n.direction(),
                price,
                SetupEvaluator.fixedLevels(n.direction(), n.price(), tick, n.strategy()),
                adopted.onTrial(n.strategy().id()),
                now));
  }

  /** The candle that is still open, put together from its 1 minute candles so far. */
  private Candle running(
      String symbol, Timeframe frame, Instant open, Candle before, BigDecimal price, Instant now) {
    List<Candle> minutes =
        candles.findLatest(symbol, Timeframe.M1, now, (int) frame.duration().toMinutes()).stream()
            .filter(c -> !c.openTime().isBefore(open))
            .toList();
    BigDecimal first = minutes.isEmpty() ? before.close() : minutes.getFirst().open();
    BigDecimal high = minutes.stream().map(Candle::high).reduce(first.max(price), BigDecimal::max);
    BigDecimal low = minutes.stream().map(Candle::low).reduce(first.min(price), BigDecimal::min);
    return new Candle(symbol, frame, open, first, high, low, price, before.volume());
  }

  /** Puts one trade together. */
  private static FormingTrade trade(
      String symbol,
      String name,
      String rule,
      TradingStyle style,
      Timeframe frame,
      Direction direction,
      BigDecimal price,
      TradeLevels levels,
      boolean practice,
      Instant now) {
    return new FormingTrade(
        symbol,
        name,
        rule,
        style,
        frame.code(),
        frame.floor(now).plus(frame.duration()),
        direction,
        price,
        levels.entry(),
        levels.stop(),
        levels.target3(),
        practice);
  }

  /** How far the price still has to go, as a share of the price. */
  private static BigDecimal distance(FormingTrade t) {
    return t.start().subtract(t.priceNow()).abs().divide(t.priceNow(), 8, RoundingMode.HALF_UP);
  }
}
