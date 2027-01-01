package ai.tradepilot.indexes;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Plays a past day of an index as if it were happening now (ADR-0200): the real {@link PaperTrader}
 * runs minute by minute on a clock that stands in that day, with a feed that hides everything
 * later. Its trades live in memory only, so they never mix with the real paper record.
 */
@Service
public class IndexPastDays {

  private static final Logger log = LoggerFactory.getLogger(IndexPastDays.class);

  /** The free feed keeps one minute candles for 30 days; the days before one are needed too. */
  private static final int DAYS_BACK = 22;

  /** Calendar days loaded before the replayed one: always holds two trading days and more. */
  private static final int DAYS_BEFORE = 7;

  /** Calendar days loaded after it, so a swing can be followed until its options run out. */
  private static final int DAYS_AFTER = 14;

  private static final Duration MINUTE = Duration.ofMinutes(1);

  /** After this the last minute of the day is known and every day trade has ended. */
  private static final LocalTime EVENING = LocalTime.of(15, 40);

  /** Loaded days kept in memory. */
  private static final int KEPT = 6;

  private final IndexCandles candles;
  private final IndexSettings indexes;
  private final IndexOptionSettings options;
  private final Clock clock;
  private final AdoptedIndexStrategies adopted;
  private final TradingDays tradingDays;

  /** The newest loaded days; a past day never changes, only what followed it can still grow. */
  private final Map<String, PastTape> loaded =
      new LinkedHashMap<>(KEPT, 0.75f, true) {
        private static final long serialVersionUID = 1L;

        @Override
        protected boolean removeEldestEntry(Map.Entry<String, PastTape> eldest) {
          return size() > KEPT;
        }
      };

  /**
   * @param candles candle feed
   * @param indexes the followed indexes
   * @param options their weekly options
   * @param clock the real time
   * @param adopted strategies the trader picked instead of the built-in rules (ADR-0201)
   */
  public IndexPastDays(
      IndexCandles candles,
      IndexSettings indexes,
      IndexOptionSettings options,
      Clock clock,
      AdoptedIndexStrategies adopted) {
    this.candles = candles;
    this.indexes = indexes;
    this.options = options;
    this.clock = clock;
    this.adopted = adopted;
    this.tradingDays = new TradingDays(indexes.holidays());
  }

  /**
   * What became of plans.
   *
   * @param trades the trades, oldest first
   * @param refused plans that were not traded, with the reason in plain words
   */
  public record Played(List<PaperTrade> trades, Map<DayPlan, String> refused) {}

  /**
   * The indexes that can be replayed.
   *
   * @return the followed indexes
   */
  public List<IndexSettings.Market> markets() {
    return indexes.markets();
  }

  /**
   * Days that are over and still in the feed.
   *
   * @return newest first
   */
  public List<LocalDate> days() {
    Instant now = clock.instant();
    LocalDate today = now.atZone(TradingDays.INDIA).toLocalDate();
    List<LocalDate> days = new ArrayList<>();
    for (LocalDate d = tradingDays.lastOver(now);
        d.isAfter(today.minusDays(DAYS_BACK));
        d = tradingDays.before(d)) {
      days.add(d);
    }
    return List.copyOf(days);
  }

  /**
   * Loads the prices around a day.
   *
   * @param market key of the index
   * @param day one of {@link #days()}
   * @return the prices
   * @throws IllegalArgumentException for an unknown index or a day that cannot be replayed
   * @throws IllegalStateException when the feed has no prices of that day
   */
  public PastTape load(String market, LocalDate day) {
    IndexSettings.Market index =
        markets().stream()
            .filter(m -> m.key().equals(market))
            .findFirst()
            .orElseThrow(() -> new IllegalArgumentException("Unknown index: " + market));
    if (!days().contains(day)) {
      throw new IllegalArgumentException(
          "Pick a trading day of the last %d days that is over.".formatted(DAYS_BACK));
    }
    LocalDate today = clock.instant().atZone(TradingDays.INDIA).toLocalDate();
    String key = market + day + today;
    synchronized (loaded) {
      PastTape known = loaded.get(key);
      if (known == null) {
        known = read(index, day);
        loaded.put(key, known);
      }
      return known;
    }
  }

  /** Reads the prices from the feed. */
  private PastTape read(IndexSettings.Market index, LocalDate day) {
    Instant from = startOf(day.minusDays(DAYS_BEFORE));
    Instant after = startOf(day.plusDays(DAYS_AFTER));
    Instant now = clock.instant();
    Instant to = after.isBefore(now) ? after : now;
    PastTape tape =
        new PastTape(
            index,
            day,
            candles.past(index.feedSymbol(), from, to),
            candles.past(options.vixSymbol(), from, to),
            candles.candles(index.feedSymbol(), CandleInterval.D1),
            options.vixSymbol());
    if (tape.today().isEmpty() || tape.vix().isEmpty()) {
      throw new IllegalStateException(
          "The price feed has no minute prices of %s on %s.".formatted(index.name(), day));
    }
    log.info("Loaded {} {}: {} minutes", index.key(), day, tape.minutes().size());
    return tape;
  }

  /**
   * Lets the scalp, intraday and swing rules trade the day.
   *
   * @param tape the day's prices
   * @return the trades, oldest first
   */
  public List<PaperTrade> rules(PastTape tape) {
    return play(tape, List.of(), true).trades();
  }

  /**
   * Trades plans made during the day, each one minute after it was decided on.
   *
   * @param tape the day's prices
   * @param plans the plans
   * @return the trades and what was not traded
   */
  public Played plans(PastTape tape, List<DayPlan> plans) {
    return play(tape, plans, false);
  }

  /** Plays the day minute by minute, then follows a swing to its end. */
  private Played play(PastTape tape, List<DayPlan> plans, boolean withRules) {
    ReplayClock then = new ReplayClock(at(tape.day(), TradingDays.OPEN).plus(MINUTE));
    MemoryPaperTrades trades = new MemoryPaperTrades();
    IndexSettings.Market market = tape.market();
    PaperTrader trader =
        new PaperTrader(tape.until(then, candles), only(market), options, trades, then, adopted);
    Map<DayPlan, String> refused = new LinkedHashMap<>();
    List<DayPlan> waiting =
        new ArrayList<>(plans.stream().sorted(Comparator.comparing(DayPlan::at)).toList());
    // A minute to think and to send the order, as for opening.
    List<DayPlan> closing =
        new ArrayList<>(
            plans.stream()
                .filter(p -> p.closeAt() != null)
                .sorted(Comparator.comparing(DayPlan::closeAt))
                .toList());
    Instant evening = at(tape.day(), EVENING);
    for (Instant now = then.instant(); !now.isAfter(evening); now = now.plus(MINUTE)) {
      then.to(now);
      if (withRules) {
        trader.check();
        continue;
      }
      trader.followOnly(market);
      while (!closing.isEmpty() && !closing.getFirst().closeAt().plus(MINUTE).isAfter(now)) {
        trader.closePlan(market, closing.removeFirst());
      }
      // A minute to think and to send the order, as live.
      while (!waiting.isEmpty() && !waiting.getFirst().at().plus(MINUTE).isAfter(now)) {
        DayPlan plan = waiting.removeFirst();
        trader.openPlan(market, plan).ifPresent(why -> refused.put(plan, why));
      }
    }
    for (PaperTrade open : trades.open()) {
      Instant end = open.closeBy().plus(Duration.ofMinutes(6));
      Instant known = tape.minutes().getLast().start().plus(MINUTE);
      // Only as far as prices exist: an older swing has ended, a newer one is valued as of now.
      then.to(end.isBefore(clock.instant()) ? end : known);
      trader.followOnly(market);
    }
    return new Played(List.copyOf(trades.trades), refused);
  }

  /** The settings with one index only. */
  private IndexSettings only(IndexSettings.Market market) {
    return new IndexSettings(
        true,
        indexes.urlTemplate(),
        List.of(market),
        indexes.lookbackDays(),
        indexes.trendDays(),
        indexes.rangeDays(),
        indexes.stopRanges(),
        indexes.targetShare(),
        indexes.costPct(),
        indexes.premiumPctPerYear(),
        indexes.holidays());
  }

  /**
   * The moments at which someone could be asked about the day.
   *
   * @param tape the day's prices
   * @param every time between two moments
   * @return the moments; the first is 9:30, the last 15:00
   */
  public List<Instant> moments(PastTape tape, Duration every) {
    List<Instant> out = new ArrayList<>();
    Instant last = at(tape.day(), LocalTime.of(15, 0));
    for (Instant t = at(tape.day(), LocalTime.of(9, 30)); !t.isAfter(last); t = t.plus(every)) {
      if (!PastTape.closedMinutes(tape.today(), t).isEmpty()) {
        out.add(t);
      }
    }
    return out;
  }

  /**
   * What was known at a moment of the day, as text for the AI.
   *
   * @param tape the day's prices
   * @param at the moment
   * @return the facts
   */
  public String facts(PastTape tape, Instant at) {
    return IndexDayFacts.describe(tape, at, options, tradingDays);
  }

  /**
   * The day's candles for the chart.
   *
   * @param tape the day's prices
   * @return 5 minute candles, oldest first
   */
  public List<Candle> chart(PastTape tape) {
    return joined(tape.today(), CandleInterval.M5);
  }

  /**
   * When the day's trading started.
   *
   * @param day the day
   * @return 9:15 India time
   */
  public static Instant open(LocalDate day) {
    return at(day, TradingDays.OPEN);
  }

  /**
   * When the day's trading ended.
   *
   * @param day the day
   * @return 15:30 India time
   */
  public static Instant close(LocalDate day) {
    return at(day, TradingDays.CLOSE);
  }

  /** Joins minutes into longer candles. */
  static List<Candle> joined(List<Candle> minutes, CandleInterval interval) {
    TreeMap<Instant, Candle> out = new TreeMap<>();
    for (Candle c : minutes) {
      Instant start = interval.startOf(c.start());
      out.merge(start, new Candle(start, c.open(), c.high(), c.low(), c.close()), Candle::with);
    }
    return List.copyOf(out.values());
  }

  private static Instant startOf(LocalDate day) {
    return day.atStartOfDay(TradingDays.INDIA).toInstant();
  }

  private static Instant at(LocalDate day, LocalTime time) {
    return day.atTime(time).atZone(TradingDays.INDIA).toInstant();
  }
}
