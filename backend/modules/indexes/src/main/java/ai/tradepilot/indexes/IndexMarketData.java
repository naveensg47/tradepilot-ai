package ai.tradepilot.indexes;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;
import org.springframework.stereotype.Service;

/**
 * What the market does now (ADR-0198): candles, the state of the day and weekly options near the
 * price. Option prices are estimates until real ones are connected, and say so.
 */
@Service
public class IndexMarketData {

  /** Strikes shown on each side of the price. */
  private static final int STRIKES_EACH_SIDE = 6;

  private static final int OPENING_MINUTES = 15;
  private static final int TREND_DAYS = 50;

  private final IndexCandles candles;
  private final IndexSettings indexes;
  private final IndexOptionSettings options;
  private final Clock clock;
  private final TradingDays tradingDays;

  /**
   * @param candles candle feed
   * @param indexes the followed indexes
   * @param options their weekly options
   * @param clock time source
   */
  public IndexMarketData(
      IndexCandles candles, IndexSettings indexes, IndexOptionSettings options, Clock clock) {
    this.candles = candles;
    this.indexes = indexes;
    this.options = options;
    this.clock = clock;
    this.tradingDays = new TradingDays(indexes.holidays());
  }

  /**
   * The newest trading day of an index. Numbers are {@code null} when the feed does not have them.
   *
   * @param market the index
   * @param open whether the exchanges trade now
   * @param nextOpen when they open next, or {@code null} while they trade
   * @param last newest price
   * @param at start of the newest one minute candle
   * @param dayOpen first price of that day
   * @param dayHigh highest price of that day
   * @param dayLow lowest price of that day
   * @param openingHigh highest price of its first 15 minutes
   * @param openingLow lowest price of its first 15 minutes
   * @param previousHigh high of the trading day before
   * @param previousLow low of the trading day before
   * @param previousClose close of the trading day before
   * @param average50 average close of 50 days, the newest price included
   * @param vix India VIX
   * @param vixAt start of its newest candle
   */
  public record MarketState(
      IndexSettings.Market market,
      boolean open,
      Instant nextOpen,
      Double last,
      Instant at,
      Double dayOpen,
      Double dayHigh,
      Double dayLow,
      Double openingHigh,
      Double openingLow,
      Double previousHigh,
      Double previousLow,
      Double previousClose,
      Double average50,
      Double vix,
      Instant vixAt) {}

  /**
   * One strike of the weekly options.
   *
   * @param strike strike
   * @param call price of the call in points
   * @param put price of the put in points
   * @param callDayLoss rupees one lot of the call loses by the same time on the next trading day if
   *     the index stands still
   * @param putDayLoss the same for the put
   */
  public record Strike(
      int strike, double call, double put, double callDayLoss, double putDayLoss) {}

  /**
   * Weekly options near the price.
   *
   * @param market the index
   * @param spot index price used
   * @param at time of that price
   * @param expiry last trading day of the options
   * @param vix India VIX used
   * @param strikes strikes, lowest first
   */
  public record OptionChain(
      IndexSettings.Market market,
      double spot,
      Instant at,
      LocalDate expiry,
      double vix,
      List<Strike> strikes) {}

  /**
   * Finds a followed index.
   *
   * @param key for example {@code NIFTY50}
   * @return the index, or empty for an unknown key
   */
  public Optional<IndexSettings.Market> market(String key) {
    return indexes.markets().stream().filter(m -> m.key().equals(key)).findFirst();
  }

  /**
   * Recent candles of an index.
   *
   * @param market the index
   * @param interval length of a candle
   * @return candles, oldest first; empty when none could be read
   */
  public List<Candle> candles(IndexSettings.Market market, CandleInterval interval) {
    return read(market.feedSymbol(), interval);
  }

  /**
   * The newest trading day of an index.
   *
   * @param market the index
   * @return its state
   */
  public MarketState state(IndexSettings.Market market) {
    Instant now = clock.instant();
    boolean open = tradingDays.isOpen(now);
    List<Candle> minutes = candles(market, CandleInterval.M1);
    List<Candle> vix = read(options.vixSymbol(), CandleInterval.M1);
    Candle vixNow = vix.isEmpty() ? null : vix.getLast();
    LocalDate day = minutes.isEmpty() ? null : dayOf(minutes.getLast());
    List<Candle> today = minutes.stream().filter(c -> dayOf(c).equals(day)).toList();
    List<Candle> opening = today.stream().limit(OPENING_MINUTES).toList();
    List<Candle> before =
        day == null
            ? List.of()
            : candles(market, CandleInterval.D1).stream()
                .filter(c -> dayOf(c).isBefore(day))
                .toList();
    Candle previous = before.isEmpty() ? null : before.getLast();
    Candle official = day == null ? null : official(market, day, now);
    Double last =
        official != null
            ? (Double) official.close()
            : today.isEmpty() ? null : today.getLast().close();
    return new MarketState(
        market,
        open,
        open ? null : nextOpen(now),
        last,
        today.isEmpty() ? null : today.getLast().start(),
        today.isEmpty() ? null : today.getFirst().open(),
        official != null ? (Double) official.high() : high(today),
        official != null ? (Double) official.low() : low(today),
        high(opening),
        low(opening),
        previous == null ? null : previous.high(),
        previous == null ? null : previous.low(),
        previous == null ? null : previous.close(),
        last == null ? null : average(before, last),
        vixNow == null ? null : vixNow.close(),
        vixNow == null ? null : vixNow.start());
  }

  /**
   * Weekly options near the price, at estimated prices.
   *
   * @param market the index
   * @return the options, or empty when the index or India VIX could not be read
   */
  public Optional<OptionChain> optionChain(IndexSettings.Market market) {
    List<Candle> minutes = candles(market, CandleInterval.M1);
    List<Candle> vix = read(options.vixSymbol(), CandleInterval.M1);
    if (minutes.isEmpty() || vix.isEmpty()) {
      return Optional.empty();
    }
    Candle newest = minutes.getLast();
    Candle official = official(market, dayOf(newest), clock.instant());
    double spot = official == null ? newest.close() : official.close();
    double vixNow = vix.getLast().close();
    double volatility = vixNow / 100 * options.vixShare();
    IndexOptionSettings.Contract contract = options.contract(market.key());
    LocalDate day = dayOf(newest);
    // After the close the day is used up: the options that matter are those of the next day.
    boolean over = tradingDays.isOver(day, clock.instant());
    LocalDate expiry = tradingDays.expiry(day, contract.expiryDay(), over ? 1 : 0);
    int daysAfter = tradingDays.between(day, expiry);
    double minute = over ? 375 : minuteOf(newest.start());
    double now = OptionPricer.years(daysAfter, minute);
    double later = daysAfter == 0 ? 0 : OptionPricer.years(daysAfter - 1, minute);
    int step = contract.strikeStep();
    int middle = (int) Math.round(spot / step) * step;
    List<Strike> strikes =
        IntStream.rangeClosed(-STRIKES_EACH_SIDE, STRIKES_EACH_SIDE)
            .map(i -> middle + i * step)
            .mapToObj(strike -> {
              double call = OptionPricer.price(spot, strike, volatility, now, true);
              double put = OptionPricer.price(spot, strike, volatility, now, false);
              return new Strike(
                  strike,
                  call,
                  put,
                  (call - OptionPricer.price(spot, strike, volatility, later, true))
                      * market.lotSize(),
                  (put - OptionPricer.price(spot, strike, volatility, later, false))
                      * market.lotSize());
            })
            .toList();
    return Optional.of(new OptionChain(market, spot, newest.start(), expiry, vixNow, strikes));
  }

  /**
   * The day's candle once trading is over, or null. The exchange's closing price is an average of
   * the last half hour, so it differs from the last minute's price.
   */
  private Candle official(IndexSettings.Market market, LocalDate day, Instant now) {
    if (!tradingDays.isOver(day, now)) {
      return null;
    }
    return candles(market, CandleInterval.D1).stream()
        .filter(c -> dayOf(c).equals(day))
        .findFirst()
        .orElse(null);
  }

  /** The India date of a candle. */
  static LocalDate dayOf(Candle candle) {
    return candle.start().atZone(TradingDays.INDIA).toLocalDate();
  }

  /** Minutes between 9:15 and a moment of the same day. */
  static double minuteOf(Instant at) {
    return (at.atZone(TradingDays.INDIA).toLocalTime().toSecondOfDay()
            - TradingDays.OPEN.toSecondOfDay())
        / 60.0;
  }

  /** Average close of the last 49 full days and the newest price, or null with fewer days. */
  static Double average(List<Candle> before, double last) {
    if (before.size() < TREND_DAYS - 1) {
      return null;
    }
    double sum =
        before.subList(before.size() - TREND_DAYS + 1, before.size()).stream()
            .mapToDouble(Candle::close)
            .sum();
    return (sum + last) / TREND_DAYS;
  }

  /** Candles, or none when the feed fails: the page then says that prices are missing. */
  private List<Candle> read(String symbol, CandleInterval interval) {
    try {
      return candles.candles(symbol, interval);
    } catch (RuntimeException e) {
      return List.of();
    }
  }

  /** When trading starts next. */
  private Instant nextOpen(Instant now) {
    LocalDate today = now.atZone(TradingDays.INDIA).toLocalDate();
    Instant first = tradingDays.nextOpen(today.minusDays(1));
    return now.isBefore(first) ? first : tradingDays.nextOpen(today);
  }

  /** Highest price, or null without candles. */
  private static Double high(List<Candle> candles) {
    return candles.isEmpty()
        ? null
        : candles.stream().mapToDouble(Candle::high).max().getAsDouble();
  }

  /** Lowest price, or null without candles. */
  private static Double low(List<Candle> candles) {
    return candles.isEmpty() ? null : candles.stream().mapToDouble(Candle::low).min().getAsDouble();
  }
}
