package ai.tradepilot.indexes;

import ai.tradepilot.workshop.PlayedTrade;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Plays a strategy over past candles as the paper trader would (ADR-0201), with the same options,
 * estimated prices and charges ({@link OptionDesk}, {@link OptionCosts}).
 *
 * <p>Nothing flatters it: a signal counts only after its candle closed and is entered at the next
 * one's first price; when a candle reaches both stop and target the stop counts; a price that jumps
 * over the stop ends the trade where trading went on; one trade at a time.
 */
final class OptionReplay {

  /** Half the gap between buying and selling price that {@link OptionCosts} takes on each fill. */
  private static final double GAP = 0.002;

  private OptionReplay() {}

  /**
   * Plays one strategy.
   *
   * @param series its candles
   * @param signals signal per candle
   * @param strategy its rules
   * @param lot units in one lot
   * @param desk prices its options, with the days on which the exchange really traded
   * @param from first candle whose signal counts
   * @return finished trades, oldest first; one still running at the end is left out
   */
  static List<PlayedTrade> play(
      IndexSeries series,
      byte[] signals,
      IndexStrategy strategy,
      int lot,
      OptionDesk desk,
      int from) {
    List<PlayedTrade> trades = new ArrayList<>();
    Instant free = Instant.EPOCH;
    LocalDate day = null;
    int today = 0;
    for (int i = from; i < signals.length - 1; i++) {
      if (signals[i] == 0
          || series.end(i).isBefore(free)
          || !strategy.mayStart(series.endTime(i))
          || strategy.type() != PaperType.SWING && !series.day(i + 1).equals(series.day(i))) {
        continue;
      }
      LocalDate entryDay = series.day(i + 1);
      today = entryDay.equals(day) ? today : 0;
      day = entryDay;
      if (today >= strategy.type().perDay()) {
        continue;
      }
      Running trade = enter(series, i, signals[i] > 0 ? Side.BUY : Side.SELL, strategy, lot, desk);
      if (trade == null) {
        continue;
      }
      PlayedTrade done = trade.follow(series, desk, i + 1);
      if (done == null) {
        break;
      }
      trades.add(done);
      today++;
      free = done.closedAt();
    }
    return trades;
  }

  /** Opens a trade at the first price after candle {@code i}, or returns null when it can't. */
  private static Running enter(
      IndexSeries series, int i, Side side, IndexStrategy strategy, int lot, OptionDesk desk) {
    double unit = strategy.unit(series, i);
    double vix = series.vix(i);
    if (Double.isNaN(unit) || Double.isNaN(vix)) {
      return null;
    }
    double price = series.candle(i + 1).open();
    Instant at = openOf(series, i + 1);
    List<OptionLeg> legs =
        desk.open(strategy.market(), strategy.type(), strategy.play(), side, price, vix, at);
    double risk = OptionDesk.risk(strategy.play(), legs);
    if (risk <= PaperTrader.SMALLEST_RISK) {
      return null;
    }
    double sign = side == Side.BUY ? 1 : -1;
    return new Running(
        sign,
        price,
        at,
        strategy.stop() > 0 ? price - sign * strategy.stop() * unit : Double.NaN,
        strategy.target() > 0 ? price + sign * strategy.target() * unit : Double.NaN,
        strategy.closeBy(at, legs.getFirst().expiry()),
        legs,
        risk * lot,
        lot,
        strategy.type() == PaperType.SWING);
  }

  /** When trading of a candle starts; a day candle is stamped with midnight. */
  private static Instant openOf(IndexSeries series, int i) {
    Instant open = series.day(i).atTime(TradingDays.OPEN).atZone(TradingDays.INDIA).toInstant();
    Instant start = series.candle(i).start();
    return start.isBefore(open) ? open : start;
  }

  /** An open trade. */
  private record Running(
      double sign,
      double entry,
      Instant openedAt,
      double stop,
      double target,
      Instant closeBy,
      List<OptionLeg> legs,
      double atRisk,
      int lot,
      boolean runsOut) {

    /** Walks it to its end; null when the candles end first. */
    PlayedTrade follow(IndexSeries series, OptionDesk desk, int first) {
      for (int k = first; k < series.size(); k++) {
        Candle c = series.candle(k);
        Instant end = series.end(k);
        if (!openOf(series, k).isBefore(closeBy)) {
          // The feed has a hole where it should have ended: the last price before it must do.
          return close(desk, series, k - 1, closeBy, series.candle(k - 1).close(), last());
        }
        double worst = sign > 0 ? c.low() : c.high();
        double best = sign > 0 ? c.high() : c.low();
        if (sign * (worst - stop) <= 0) {
          double price = sign * (c.open() - stop) < 0 ? c.open() : stop;
          return close(desk, series, k, end, price, PaperTrade.ExitReason.STOP);
        }
        if (sign * (best - target) >= 0) {
          return close(desk, series, k, end, target, PaperTrade.ExitReason.TARGET);
        }
        if (!end.isBefore(closeBy)) {
          return close(desk, series, k, end, c.close(), last());
        }
      }
      return null;
    }

    private PaperTrade.ExitReason last() {
      return runsOut ? PaperTrade.ExitReason.EXPIRY : PaperTrade.ExitReason.TIME;
    }

    /** Books the end. */
    private PlayedTrade close(
        OptionDesk desk,
        IndexSeries series,
        int k,
        Instant at,
        double price,
        PaperTrade.ExitReason why) {
      boolean expired = why == PaperTrade.ExitReason.EXPIRY;
      List<OptionLeg> done =
          expired ? OptionDesk.expired(legs, price) : desk.closing(legs, price, series.vix(k), at);
      double points =
          done.stream().map(OptionLeg::gain).reduce(BigDecimal.ZERO, BigDecimal::add).doubleValue();
      double charges = OptionCosts.charges(done, lot, expired).doubleValue();
      double gaps =
          done.stream()
                  .mapToDouble(
                      l -> l.entry().doubleValue() + (expired ? 0 : l.last().doubleValue()))
                  .sum()
              * GAP
              * lot;
      return new PlayedTrade(
          openedAt,
          at,
          (int) sign,
          entry,
          price,
          (points * lot - charges) / atRisk,
          (charges + gaps) / atRisk,
          why.name());
    }
  }
}
