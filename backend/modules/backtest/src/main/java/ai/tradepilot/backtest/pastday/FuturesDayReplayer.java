package ai.tradepilot.backtest.pastday;

import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.analysis.pasttest.PastQuestion;
import ai.tradepilot.analysis.pasttest.PastReadJudge;
import ai.tradepilot.analysis.setup.Bars;
import ai.tradepilot.backtest.aitest.PastMarket;
import ai.tradepilot.backtest.aitest.PastMarketLoader;
import ai.tradepilot.backtest.aitest.TradeFollower;
import ai.tradepilot.backtest.research.adopt.AdoptedStrategyRepository;
import ai.tradepilot.backtest.research.engine.SimulatedTrade;
import ai.tradepilot.backtest.research.search.ResearchInputs;
import ai.tradepilot.backtest.research.search.StrategyReplay;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.strategy.AdoptedStrategy;
import ai.tradepilot.marketdata.MarketDataProperties;
import ai.tradepilot.signal.basis.StrategyName;
import ai.tradepilot.signal.multiday.MultiDayReplay;
import ai.tradepilot.signal.multiday.MultiDayRepository;
import ai.tradepilot.signal.multiday.MultiDaySettings;
import ai.tradepilot.signal.pipeline.MarketHours;
import ai.tradepilot.signal.style.TradeTypeSettings;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.IntStream;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Past days of Bitcoin and gold on Delta (ADR-0200): the user's strategies in use, the 5-day
 * breakout rule and the AI's own read, with full costs. A day runs from midnight to midnight in
 * India.
 */
@Component
class FuturesDayReplayer implements DayReplayer {

  private static final Logger log = LoggerFactory.getLogger(FuturesDayReplayer.class);

  private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

  /** Days that can be picked. */
  private static final int DAYS = 30;

  /** Extra days of candles for a strategy's indicators and market labels. */
  private static final int WARM_UP_DAYS = 30;

  /** Prices newer than this are not loaded again; they only matter for trades still running. */
  private static final Duration FRESH = Duration.ofMinutes(15);

  private static final String SIZE = "Every trade risks $100, fees and slippage included.";
  private static final String FLAT = "The day starts with no open trade.";

  private final PastMarketLoader loader;
  private final AdoptedStrategyRepository adopted;
  private final ResearchInputs inputs;
  private final MultiDayRepository multiDay;
  private final MultiDaySettings multiDaySettings;
  private final TradeTypeSettings types;
  private final MarketHours hours;
  private final MarketDataProperties marketData;
  private final PastReadJudge judge;
  private final Clock clock;

  /** A loaded market and when it was loaded. */
  private record Loaded(PastMarket market, Instant at) {}

  private final Map<String, Loaded> loaded = new HashMap<>();

  /**
   * @param loader loads past candles and costs
   * @param adopted the strategies in use
   * @param inputs candles, costs and limits of strategy replays
   * @param multiDay stored switch of the 5-day breakout rule; read from here because the live
   *     rule's own class can reach the exchange, which nothing in research may
   * @param multiDaySettings its numbers
   * @param types kinds of trade each market takes
   * @param hours when each market can be traded
   * @param marketData markets followed
   * @param judge knows the AI's instructions
   * @param clock time source
   */
  FuturesDayReplayer(
      PastMarketLoader loader,
      AdoptedStrategyRepository adopted,
      ResearchInputs inputs,
      MultiDayRepository multiDay,
      MultiDaySettings multiDaySettings,
      TradeTypeSettings types,
      MarketHours hours,
      MarketDataProperties marketData,
      PastReadJudge judge,
      Clock clock) {
    this.loader = loader;
    this.adopted = adopted;
    this.inputs = inputs;
    this.multiDay = multiDay;
    this.multiDaySettings = multiDaySettings;
    this.types = types;
    this.hours = hours;
    this.marketData = marketData;
    this.judge = judge;
    this.clock = clock;
  }

  /** {@inheritDoc} */
  @Override
  public List<DayMarket> markets() {
    LocalDate today = clock.instant().atZone(INDIA).toLocalDate();
    return marketData.symbols().stream()
        .map(symbol ->
            new DayMarket(
                symbol,
                name(symbol),
                "DELTA",
                IntStream.rangeClosed(1, DAYS)
                    .mapToObj(today::minusDays)
                    .filter(d -> open(symbol, d.atTime(LocalTime.NOON).atZone(INDIA).toInstant()))
                    .toList()))
        .toList();
  }

  private static String name(String symbol) {
    return symbol.startsWith("BTC") ? "Bitcoin" : symbol.startsWith("XAU") ? "Gold" : symbol;
  }

  /** {@inheritDoc} */
  @Override
  public DayChart chart(String market, LocalDate day) {
    Bars bars = market(market).bars();
    Instant from = start(day);
    Instant to = start(day.plusDays(1));
    List<DayChart.Bar> candles = new ArrayList<>();
    for (int i = bars.indexAtOrAfter(from.getEpochSecond());
        i < bars.size() && bars.openTime(i) < to.getEpochSecond();
        i++) {
      candles.add(
          new DayChart.Bar(
              Instant.ofEpochSecond(bars.openTime(i)),
              bars.open(i),
              bars.high(i),
              bars.low(i),
              bars.close(i)));
    }
    if (candles.isEmpty()) {
      throw new IllegalStateException("There are no prices of this day.");
    }
    return new DayChart(INDIA.getId(), "USD", from, to, candles);
  }

  /** {@inheritDoc} */
  @Override
  public DayResult rules(UUID userId, String market, LocalDate day) {
    List<String> notes = new ArrayList<>(List.of(SIZE, FLAT));
    List<DayTrade> wanted = new ArrayList<>(breakouts(market, day));
    List<AdoptedStrategy> own =
        adopted.active(userId).stream().filter(s -> s.symbol().equals(market)).toList();
    boolean pickedLater = false;
    for (AdoptedStrategy strategy : own) {
      Optional<String> closed = types.closedReason(market, strategy.style());
      if (closed.isPresent()) {
        notes.add(closed.get());
        continue;
      }
      wanted.addAll(signals(userId, strategy, day));
      pickedLater |=
          strategy.adoptedAt() != null && strategy.adoptedAt().isAfter(start(day.plusDays(1)));
    }
    if (pickedLater) {
      notes.add(
          "You picked a strategy after this day, with prices that include it, so its result here"
              + " can look better than it will be.");
    }
    if (own.isEmpty()) {
      notes.add("You have no strategy in use for this market; only the 5-day breakout ran.");
    }
    notes.add(
        "A trade is closed whole at its stop or target here. The sideways trial and news trades are"
            + " not replayed.");
    log.info("Replayed {} {}: {} trade(s) wanted", market, day, wanted.size());
    return OneAtATime.pick(wanted, notes);
  }

  /** Trades one strategy would have opened on the day. */
  private List<DayTrade> signals(UUID userId, AdoptedStrategy s, LocalDate day) {
    Instant from = start(day);
    long to = start(day.plusDays(1)).getEpochSecond();
    int days = (int) Duration.between(from, clock.instant()).toDays() + 1 + WARM_UP_DAYS;
    StrategyName words = StrategyName.of(s.family());
    List<DayTrade> out = new ArrayList<>();
    for (SimulatedTrade t :
        StrategyReplay.tradesSince(inputs, s, inputs.limits(userId), days, from, line -> {})) {
      if (t.entryTime() < from.getEpochSecond()
          || t.entryTime() >= to
          || !open(s.symbol(), Instant.ofEpochSecond(t.entryTime()))) {
        continue;
      }
      boolean running = t.reason() == SimulatedTrade.Exit.END_OF_DATA;
      double sign = t.direction();
      out.add(
          new DayTrade(
              s.style().name(),
              words.name(),
              t.direction() > 0 ? "BUY" : "SELL",
              words.meaning(),
              Instant.ofEpochSecond(t.entryTime()),
              t.entryPrice(),
              t.entryPrice() - sign * s.stopPoints().doubleValue(),
              t.entryPrice() + sign * s.targetPoints().doubleValue(),
              running ? null : Instant.ofEpochSecond(t.exitTime()),
              t.exitPrice(),
              running ? "OPEN" : t.reason().name(),
              FuturesDesk.money(t.r()),
              FuturesDesk.RISK));
    }
    return out;
  }

  /** Trades the 5-day breakout rule would have opened on the day, one after the other. */
  private List<DayTrade> breakouts(String symbol, LocalDate day) {
    if (!multiDay.findEnabled().orElse(multiDaySettings.enabled())
        || !multiDaySettings.symbols().contains(symbol)) {
      return List.of();
    }
    PastMarket market = market(symbol);
    Bars bars = market.bars();
    TradeFollower follower = new TradeFollower(bars, market.costs(), FuturesDesk.NO_LIMIT);
    StrategyName words = StrategyName.of(SetupType.MULTI_DAY_BREAKOUT);
    Instant end = start(day.plusDays(1));
    List<DayTrade> out = new ArrayList<>();
    Instant first = Timeframe.H1.floor(start(day)).plus(Timeframe.H1.duration());
    for (Instant at = first; at.isBefore(end); at = at.plus(Timeframe.H1.duration())) {
      if (!open(symbol, at) || (!out.isEmpty() && !OneAtATime.ended(out.getLast(), at))) {
        continue;
      }
      List<Candle> known = market.known(Timeframe.H1, at, multiDaySettings.candlesNeeded());
      if (known.isEmpty() || !known.getLast().closeTime().equals(at)) {
        continue;
      }
      Optional<MultiDayReplay.Start> start =
          MultiDayReplay.at(known, multiDaySettings, market.instrument().tickSize());
      if (start.isEmpty()) {
        continue;
      }
      var levels = start.get().levels();
      DayTrade trade =
          FuturesDesk.follow(
              follower,
              bars.indexAtOrAfter(at.getEpochSecond()),
              at.getEpochSecond(),
              start.get().direction(),
              TradingStyle.SWING,
              words.name(),
              words.meaning(),
              levels.entry().doubleValue(),
              levels.stop().doubleValue(),
              levels.target1().doubleValue(),
              false,
              market.read(at).map(r -> r.indicators().atr14()).orElse(0.0));
      if (trade != null) {
        out.add(trade);
      }
    }
    return out;
  }

  /** {@inheritDoc} */
  @Override
  public String version() {
    return judge.versions().getFirst().tag();
  }

  /** {@inheritDoc} */
  @Override
  public List<Integer> steps() {
    return List.of(120, 60, 30);
  }

  /** {@inheritDoc} */
  @Override
  public List<Instant> moments(String market, LocalDate day, Duration every) {
    PastMarket past = market(market);
    Instant end = start(day.plusDays(1));
    List<Instant> out = new ArrayList<>();
    for (Instant at = start(day); at.isBefore(end); at = at.plus(every)) {
      if (open(market, at) && past.read(at).isPresent()) {
        out.add(at);
      }
    }
    return out;
  }

  /** {@inheritDoc} */
  @Override
  public PastQuestion question(String market, LocalDate day, Instant at) {
    return new PastQuestion(
        Long.toString(at.getEpochSecond()),
        market(market)
            .read(at)
            .orElseThrow(() -> new IllegalStateException("The prices of this day are incomplete")));
  }

  /** {@inheritDoc} */
  @Override
  public DayResult answers(String market, LocalDate day, List<DayAnswer> answers) {
    return new FuturesDesk(market(market), at -> open(market, at))
        .play(
            answers,
            start(day),
            start(day.plusDays(1)),
            List.of(
                SIZE,
                FLAT,
                "The AI did not see news, the order book, funding or other markets, which it has"
                    + " when it trades live. It closes whole at its first target or stop here."));
  }

  /** {@inheritDoc} */
  @Override
  public DayResult orders(String market, LocalDate day, List<PlayerOrder> orders) {
    return new FuturesDesk(market(market), at -> open(market, at))
        .own(orders, start(day.plusDays(1)), List.of(SIZE, FLAT));
  }

  /** A market's prices up to now, loaded again after a while. */
  private PastMarket market(String symbol) {
    if (!marketData.symbols().contains(symbol)) {
      throw new IllegalArgumentException("Unknown market: " + symbol);
    }
    synchronized (loaded) {
      Instant now = clock.instant();
      Loaded known = loaded.get(symbol);
      if (known == null || known.at().plus(FRESH).isBefore(now)) {
        Instant from = start(now.atZone(INDIA).toLocalDate().minusDays(DAYS));
        known = new Loaded(loader.load(symbol, from, line -> {}), now);
        loaded.put(symbol, known);
      }
      return known.market();
    }
  }

  private boolean open(String symbol, Instant at) {
    return hours.closedReason(symbol, at).isEmpty();
  }

  private static Instant start(LocalDate day) {
    return day.atStartOfDay(INDIA).toInstant();
  }
}
