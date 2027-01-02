package ai.tradepilot.indexes;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import java.util.function.ToDoubleFunction;
import java.util.stream.IntStream;
import java.util.stream.Stream;

/**
 * Prices the options of a past day at every moment of it (ADR-0213), with the same estimate the
 * trades of that day were opened and closed at, so the screen and the results always agree.
 */
final class PastOptions {

  private static final Duration MINUTE = Duration.ofMinutes(1);

  /** Strikes priced beyond the day's lowest and highest price: as far as the widest spread. */
  private static final int STRIKES_BEYOND = 12;

  private final IndexOptionSettings settings;
  private final TradingDays tradingDays;
  private final OptionDesk desk;

  /**
   * @param settings option contracts and volatility
   * @param tradingDays calendar of that time
   */
  PastOptions(IndexOptionSettings settings, TradingDays tradingDays) {
    this.settings = settings;
    this.tradingDays = tradingDays;
    this.desk = new OptionDesk(settings, tradingDays);
  }

  /**
   * Follows a trade's options from its start to its end, or to the end of the day.
   *
   * @param tape the day's prices
   * @param trade a trade opened on that day
   * @return their worth after every minute
   */
  OptionPath path(PastTape tape, PaperTrade trade) {
    TreeMap<Instant, Double> vix = vix(tape);
    List<OptionPath.Minute> out = new ArrayList<>();
    for (Candle c : tape.today()) {
      Instant at = c.start().plus(MINUTE);
      if (at.isBefore(trade.openedAt())) {
        continue;
      }
      if (trade.closedAt() != null && !at.isBefore(trade.closedAt())) {
        break;
      }
      List<OptionLeg> now = desk.closing(trade.legs(), c.close(), vixAt(vix, at), at);
      out.add(minute(at, trade.valued(now, at)));
    }
    boolean endedToday =
        trade.closedAt() != null
            && trade.closedAt().atZone(TradingDays.INDIA).toLocalDate().equals(tape.day());
    if (endedToday) {
      // The last point is the booked result itself, which an expiry values differently.
      out.add(minute(trade.closedAt(), trade));
    }
    return new OptionPath(out);
  }

  private static OptionPath.Minute minute(Instant at, PaperTrade trade) {
    return new OptionPath.Minute(
        at, trade.legs().stream().map(OptionLeg::last).toList(), trade.net());
  }

  /**
   * The option chains of the day: the nearest expiry, and on an expiry day also the next one, which
   * swings use.
   *
   * @param tape the day's prices
   * @return one chain or two
   */
  List<PastChain> chains(PastTape tape) {
    IndexOptionSettings.Contract contract = settings.contract(tape.market().key());
    return Stream.of(0, 1)
        .map(left -> tradingDays.expiry(tape.day(), contract.expiryDay(), left))
        .distinct()
        .map(expiry -> chain(tape, expiry, contract.strikeStep()))
        .toList();
  }

  private PastChain chain(PastTape tape, LocalDate expiry, int step) {
    List<Candle> today = tape.today();
    double low = today.stream().mapToDouble(Candle::low).min().orElseThrow();
    double high = today.stream().mapToDouble(Candle::high).max().orElseThrow();
    int first = (int) Math.round(low / step) - STRIKES_BEYOND;
    int last = (int) Math.round(high / step) + STRIKES_BEYOND;
    List<Integer> strikes = IntStream.rangeClosed(first, last).mapToObj(i -> i * step).toList();
    TreeMap<Instant, Double> vix = vix(tape);
    List<PastChain.Step> steps =
        IndexPastDays.joined(today, CandleInterval.M5).stream()
            .map(c ->
                step(c.start().plus(CandleInterval.M5.length()), c.close(), vix, expiry, strikes))
            .toList();
    PastChain.Step before =
        tape.minutes().stream()
            .filter(c -> IndexMarketData.dayOf(c).isBefore(tape.day()))
            .reduce((a, b) -> b)
            .map(c -> step(c.start().plus(MINUTE), c.close(), vix, expiry, strikes))
            .orElse(null);
    return new PastChain(expiry, strikes, before, steps);
  }

  /** Prices every strike at one moment. */
  private PastChain.Step step(
      Instant at,
      double spot,
      TreeMap<Instant, Double> vix,
      LocalDate expiry,
      List<Integer> strikes) {
    double fear = vixAt(vix, at);
    ToDoubleFunction<Integer> call = k -> desk.value(k, true, expiry, spot, fear, at);
    ToDoubleFunction<Integer> put = k -> desk.value(k, false, expiry, spot, fear, at);
    return new PastChain.Step(at, spot, prices(strikes, call), prices(strikes, put));
  }

  private static List<Double> prices(List<Integer> strikes, ToDoubleFunction<Integer> price) {
    return strikes.stream()
        .map(k -> OptionCosts.points(price.applyAsDouble(k)).doubleValue())
        .toList();
  }

  /** India VIX by the moment each value was known. */
  private static TreeMap<Instant, Double> vix(PastTape tape) {
    TreeMap<Instant, Double> out = new TreeMap<>();
    for (Candle c : tape.vix()) {
      out.put(c.start().plus(MINUTE), c.close());
    }
    return out;
  }

  /** The newest known value; the oldest one when the moment is older. */
  private static double vixAt(TreeMap<Instant, Double> vix, Instant at) {
    var known = vix.floorEntry(at);
    return (known == null ? vix.firstEntry() : known).getValue();
  }
}
