package ai.tradepilot.indexes;

import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.workshop.Adoption;
import ai.tradepilot.workshop.PlayedTrade;
import ai.tradepilot.workshop.StrategyAccount;
import ai.tradepilot.workshop.StrategyCard;
import ai.tradepilot.workshop.StrategyShelf;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

/**
 * Plugs Nifty and Sensex into the strategy workshop (ADR-0201): which strategies to try, how they
 * trade on past prices, and which of them the paper trader uses. Free prices, no AI, no order.
 */
@Component
public class ZerodhaStrategies implements StrategyAccount, AdoptedIndexStrategies {

  /** Key of the account. */
  public static final String KEY = "zerodha";

  /** Candles skipped at the start, so that the slowest average has settled. */
  private static final int WARM_UP = 250;

  /** Close to what one lot costs: a scalp risks about Rs 6,000 to 9,000. */
  private static final Stake STAKE = new Stake("INR", 200_000, 10_000);

  private static final Map<PaperType, List<CandleInterval>> CANDLES =
      Map.of(
          PaperType.SCALP, List.of(CandleInterval.M5),
          PaperType.INTRADAY, List.of(CandleInterval.M5, CandleInterval.M15, CandleInterval.H1),
          PaperType.SWING, List.of(CandleInterval.H1, CandleInterval.D1));

  /** Stop, target and longest life in minutes. */
  private record Exit(double stop, double target, int hold) {}

  private final CandleHistory history;
  private final IndexSettings indexes;
  private final IndexOptionSettings options;
  private final StrategyShelf shelf;

  /**
   * @param history past candles
   * @param indexes the followed indexes
   * @param options their weekly options
   * @param shelf the strategies in use
   */
  public ZerodhaStrategies(
      CandleHistory history,
      IndexSettings indexes,
      IndexOptionSettings options,
      StrategyShelf shelf) {
    this.history = history;
    this.indexes = indexes;
    this.options = options;
    this.shelf = shelf;
  }

  /** {@inheritDoc} */
  @Override
  public String key() {
    return KEY;
  }

  /** {@inheritDoc} */
  @Override
  public List<Market> markets() {
    return indexes.markets().stream().map(m -> new Market(m.key(), m.name())).toList();
  }

  /** {@inheritDoc} */
  @Override
  public Stake stake() {
    return STAKE;
  }

  /** {@inheritDoc} */
  @Override
  public Optional<Adopted> inUse(String market, PaperType type) {
    return shelf
        .inUse(KEY, market, TradingStyle.valueOf(type.name()))
        .map(Adoption::card)
        .map(c -> new Adopted(new PaperTrade.By(c.id(), c.name()), IndexStrategy.of(c)));
  }

  /** {@inheritDoc} The rules of ADR-0198. */
  @Override
  public List<BuiltIn> builtIns() {
    return indexes.markets().stream()
        .flatMap(m ->
            Arrays.stream(PaperType.values())
                .map(t -> new BuiltIn(IndexStrategy.builtIn(m.key(), t).card(), t.pastTest())))
        .toList();
  }

  /** {@inheritDoc} The built-in rules and the strategies in use. */
  @Override
  public List<StrategyCard> regulars() {
    return Stream.concat(
            builtIns().stream().map(BuiltIn::card),
            shelf.history(KEY).stream().filter(a -> a.endedAt() == null).map(Adoption::card))
        .toList();
  }

  /** Everything needed to play strategies on one index. */
  private record Desk(
      IndexSettings.Market market, Map<CandleInterval, IndexSeries> series, OptionDesk options) {}

  /** Loads the candles of some lengths. */
  private Desk desk(IndexSettings.Market market, List<CandleInterval> lengths) {
    String symbol = market.feedSymbol();
    List<Candle> days = history.all(symbol, CandleInterval.D1);
    Map<CandleInterval, IndexSeries> series = new EnumMap<>(CandleInterval.class);
    for (CandleInterval length : lengths) {
      // 15 minutes are joined from 5, so they share the history that grows.
      CandleInterval source = length == CandleInterval.M15 ? CandleInterval.M5 : length;
      List<Candle> candles = source == CandleInterval.D1 ? days : history.all(symbol, source);
      List<Candle> vix = history.all(options.vixSymbol(), source);
      series.put(
          length,
          new IndexSeries(
              length,
              length == source ? candles : IndexSeries.joined(candles, length),
              days,
              length == source ? vix : IndexSeries.joined(vix, length)));
    }
    TradingDays calendar =
        IndexSeries.calendar(days, new TradingDays(indexes.holidays()), indexes.holidays());
    return new Desk(market, series, new OptionDesk(options, calendar));
  }

  /** {@inheritDoc} */
  @Override
  public Tries tries(Consumer<String> progress) {
    List<Desk> desks = new ArrayList<>();
    for (IndexSettings.Market market : indexes.markets()) {
      progress.accept("Loading prices of " + market.name());
      desks.add(
          desk(
              market,
              List.of(
                  CandleInterval.M5, CandleInterval.M15, CandleInterval.H1, CandleInterval.D1)));
    }
    return new IndexTries(desks);
  }

  /** {@inheritDoc} */
  @Override
  public List<PlayedTrade> playSince(StrategyCard card, Instant since) {
    IndexStrategy strategy = IndexStrategy.of(card);
    IndexSettings.Market market =
        indexes.markets().stream()
            .filter(m -> m.key().equals(strategy.market()))
            .findFirst()
            .orElseThrow();
    Desk desk = desk(market, List.of(strategy.candle()));
    IndexSeries series = desk.series().get(strategy.candle());
    int first = series.size();
    while (first > 0 && series.end(first - 1).isAfter(since)) {
      first--;
    }
    return OptionReplay.play(
        series,
        strategy.setup().signals(strategy.params(), series),
        strategy,
        market.lotSize(),
        desk.options(),
        first);
  }

  /** Every combination worth trying. */
  private record IndexTries(List<Desk> desks) implements Tries {

    /** {@inheritDoc} */
    @Override
    public Instant from() {
      return desks.stream()
          .flatMap(d -> d.series().values().stream())
          .filter(s -> s.size() > WARM_UP)
          .map(s -> s.end(WARM_UP))
          .min(Instant::compareTo)
          .orElseThrow(() -> new IllegalStateException("The price feed has too little history"));
    }

    /** {@inheritDoc} */
    @Override
    public Instant to() {
      return desks.stream()
          .flatMap(d -> d.series().values().stream())
          .filter(s -> s.size() > 0)
          .map(s -> s.end(s.size() - 1))
          .max(Instant::compareTo)
          .orElseThrow();
    }

    /** {@inheritDoc} */
    @Override
    public void each(Consumer<Try> consumer) {
      for (Desk desk : desks) {
        for (PaperType type : PaperType.values()) {
          for (CandleInterval length : CANDLES.get(type)) {
            IndexSeries series = desk.series().get(length);
            if (series.size() > WARM_UP) {
              each(desk, type, length, series, consumer);
            }
          }
        }
      }
    }

    /** All entries, holdings and exits on one candle length. */
    private static void each(
        Desk desk,
        PaperType type,
        CandleInterval length,
        IndexSeries series,
        Consumer<Try> consumer) {
      Instant from = series.end(WARM_UP);
      Instant to = series.end(series.size() - 1);
      for (IndexSetup setup : IndexSetup.fitting(type, length)) {
        for (Map<String, Integer> params : setup.grid(length)) {
          byte[] signals = setup.signals(params, series);
          for (IndexPlay play : IndexPlay.values()) {
            for (Exit exit : exits(type)) {
              IndexStrategy strategy =
                  new IndexStrategy(
                      desk.market().key(),
                      type,
                      length,
                      setup,
                      params,
                      play,
                      exit.stop(),
                      exit.target(),
                      exit.hold());
              consumer.accept(
                  new Try(
                      strategy.card(),
                      OptionReplay.play(
                          series,
                          signals,
                          strategy,
                          desk.market().lotSize(),
                          desk.options(),
                          WARM_UP),
                      from,
                      to));
            }
          }
        }
      }
    }

    /** Stops, targets and lives to try: in usual candles for scalps, in usual days otherwise. */
    private static List<Exit> exits(PaperType type) {
      List<Exit> out = new ArrayList<>();
      double[] stops =
          type == PaperType.SCALP ? new double[] {1.5, 2, 3} : new double[] {0.25, 0.5, 0};
      double[] targets = type == PaperType.SCALP ? new double[] {2, 4} : new double[] {0.5, 0};
      int[] holds = type == PaperType.SCALP ? new int[] {30, 60} : new int[] {0};
      if (type == PaperType.SWING) {
        stops = new double[] {1, 0};
        targets = new double[] {1, 2, 0};
      }
      for (double stop : stops) {
        for (double target : targets) {
          for (int hold : holds) {
            out.add(new Exit(stop, target, hold));
          }
        }
      }
      return out;
    }
  }
}
