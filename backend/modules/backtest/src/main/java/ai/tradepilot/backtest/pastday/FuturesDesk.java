package ai.tradepilot.backtest.pastday;

import ai.tradepilot.analysis.judge.ReadyTrade;
import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.setup.Bars;
import ai.tradepilot.backtest.aitest.PastMarket;
import ai.tradepilot.backtest.aitest.TradeFollower;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.signal.ailed.ArmedTrade;
import ai.tradepilot.signal.ailed.ReadyTradeBook;
import ai.tradepilot.signal.decision.Evaluation;
import ai.tradepilot.signal.decision.TradeSignal;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

/**
 * Trades the AI's answers on a past day of Bitcoin or gold, candle by candle (ADR-0200). It follows
 * the live rules: every plan passes the live checks as they stood then, waiting trades are armed,
 * replaced and dropped as in {@link ReadyTradeBook}, and one trade runs at a time.
 */
final class FuturesDesk {

  /** What each replayed trade risks, a round number that is easy to scale. */
  static final BigDecimal RISK = BigDecimal.valueOf(100);

  /** Live trades are not closed on time, so a replayed one runs until its stop or target. */
  static final Duration NO_LIMIT = Duration.ofDays(400);

  /** Smallest stop of the user's own trades, in normal candle ranges. */
  private static final double SMALLEST_OWN_STOP = 0.5;

  private final PastMarket market;
  private final Bars bars;
  private final TradeFollower follower;
  private final Predicate<Instant> open;

  private final List<DayTrade> trades = new ArrayList<>();
  private final List<DayResult.Missed> missed = new ArrayList<>();
  private final List<ArmedTrade> waiting = new ArrayList<>();

  /**
   * @param market the market's past
   * @param open whether the autopilot could open a trade at a moment
   */
  FuturesDesk(PastMarket market, Predicate<Instant> open) {
    this.market = market;
    this.bars = market.bars();
    this.follower = new TradeFollower(bars, market.costs(), NO_LIMIT);
    this.open = open;
  }

  /**
   * Plays the day.
   *
   * @param answers the AI's answers
   * @param from start of the day
   * @param to end of the day
   * @param notes notes for the result
   * @return what became of the answers
   */
  DayResult play(List<DayAnswer> answers, Instant from, Instant to, List<String> notes) {
    Map<Long, SetupJudgement> reads = new HashMap<>();
    for (DayAnswer a : answers) {
      if (a.judgement() != null) {
        reads.put(a.at().getEpochSecond(), a.judgement());
      }
    }
    for (int i = bars.indexAtOrAfter(from.getEpochSecond());
        i > 0 && i < bars.size() && bars.openTime(i) < to.getEpochSecond();
        i++) {
      SetupJudgement read = reads.get(bars.openTime(i));
      if (read != null) {
        take(read, i);
      }
      watch(i);
    }
    return new DayResult(trades, missed, notes);
  }

  /**
   * Trades the user's own orders (ADR-0202): each goes in at the open of the next candle, one at a
   * time, and ends at its stop, its target or when the user closes it.
   *
   * @param orders the orders, in any order
   * @param to end of the day
   * @param notes notes for the result
   * @return what became of them
   */
  DayResult own(List<PlayerOrder> orders, Instant to, List<String> notes) {
    for (PlayerOrder order :
        orders.stream().sorted(java.util.Comparator.comparing(PlayerOrder::at)).toList()) {
      int i = bars.indexAtOrAfter(order.at().getEpochSecond());
      String why = own(order, i, to);
      if (why != null) {
        missed.add(
            new DayResult.Missed(
                order.at(), Words.trade(order.type().name(), order.side().name()), why));
      }
    }
    return new DayResult(trades, missed, notes);
  }

  /** Opens and follows one order; returns why not, or {@code null}. */
  private String own(PlayerOrder order, int i, Instant to) {
    if (i <= 0 || i >= bars.size() || bars.openTime(i) >= to.getEpochSecond()) {
      return "The day was over.";
    }
    Instant at = Instant.ofEpochSecond(bars.openTime(i));
    if (!open.test(at)) {
      return "The market was closed for new trades.";
    }
    if (!trades.isEmpty() && !OneAtATime.ended(trades.getLast(), at)) {
      return "Another trade was running on this market.";
    }
    int sign = order.side() == PlayerOrder.Side.BUY ? 1 : -1;
    double price = bars.close(i - 1);
    double atr = market.read(at).map(r -> r.indicators().atr14()).orElse(0.0);
    double stop = (price - order.stop()) * sign;
    if (stop <= 0 || (order.target() - price) * sign <= 0) {
      return "The price had already passed its stop or its target.";
    }
    if (!(atr > 0) || stop < atr * SMALLEST_OWN_STOP) {
      return "Its stop was inside the normal swings of the price.";
    }
    Duration held = order.heldFrom(at).orElse(NO_LIMIT);
    if (held.compareTo(Duration.ZERO) <= 0) {
      return "You closed it before it went in.";
    }
    DayTrade trade =
        follow(
            order.closeAt() == null ? follower : new TradeFollower(bars, market.costs(), held),
            i,
            bars.openTime(i),
            sign > 0 ? Direction.LONG : Direction.SHORT,
            order.type(),
            Words.OWN_TRADE,
            Words.OWN_REASON,
            price,
            order.stop(),
            order.target(),
            false,
            atr);
    if (trade == null) {
      return "There were no prices to trade on.";
    }
    trades.add(trade.ended().equals("TIME") ? trade.endedBy("HAND") : trade);
    return null;
  }

  /** Acts on a read at the open of a candle: its own trade, then its waiting trades. */
  private void take(SetupJudgement read, int i) {
    Instant at = Instant.ofEpochSecond(bars.openTime(i));
    double price = bars.close(i - 1);
    double atr = market.read(at).map(r -> r.indicators().atr14()).orElse(0.0);
    if (!(atr > 0)) {
      return;
    }
    Direction now = null;
    if (read.trade() && enter(read, price, i, atr, false)) {
      now = read.direction();
    }
    Direction side = ReadyTradeBook.side(read.readyTrades(), now);
    if (side != null) {
      waiting.removeIf(w -> w.idea().direction() != side);
    }
    for (ReadyTrade idea : read.readyTrades()) {
      if (idea.direction() != side) {
        continue;
      }
      waiting.removeIf(w ->
          Math.abs(w.idea().trigger() - idea.trigger()) <= ReadyTradeBook.SAME_LEVEL_ATR * atr);
      waiting.add(
          new ArmedTrade(
              null,
              market.symbol(),
              0L,
              idea,
              idea.conviction(),
              atr,
              price,
              at,
              at.plus(Duration.ofMinutes(idea.validMinutes()))));
      if (waiting.size() > ReadyTradeBook.MAX_WAITING) {
        waiting.removeFirst();
      }
    }
  }

  /** Looks whether a waiting trade got its price in a candle. */
  private void watch(int i) {
    Instant opened = Instant.ofEpochSecond(bars.openTime(i));
    for (Iterator<ArmedTrade> it = waiting.iterator(); it.hasNext(); ) {
      ArmedTrade w = it.next();
      double first = bars.open(i);
      if (!opened.isBefore(w.expiresAt()) || w.stoppedBy(first)) {
        it.remove();
      } else if (w.triggeredBy(first)) {
        it.remove();
        if (!w.chasedBy(first)) {
          enter(asTrade(w.idea()), first, i, w.atr(), false);
        }
      } else if (w.triggeredBy(bars.low(i)) || w.triggeredBy(bars.high(i))) {
        it.remove();
        enter(asTrade(w.idea()), w.idea().trigger(), i, w.atr(), true);
      } else if (w.stoppedBy(bars.low(i)) || w.stoppedBy(bars.high(i))) {
        it.remove();
      }
    }
  }

  /** Opens a trade when nothing stands in its way, and follows it to its end. */
  private boolean enter(SetupJudgement plan, double price, int i, double atr, boolean inside) {
    Instant at = Instant.ofEpochSecond(bars.openTime(i));
    if (!open.test(at)) {
      return refuse(plan, at, "The market was closed for new trades.");
    }
    if (!trades.isEmpty() && !OneAtATime.ended(trades.getLast(), at)) {
      return refuse(plan, at, "Another trade was running on this market.");
    }
    Evaluation checked = market.check(plan, BigDecimal.valueOf(price), at, atr);
    if (checked instanceof Evaluation.Rejected r) {
      return refuse(plan, at, r.detail());
    }
    TradeSignal signal = ((Evaluation.Accepted) checked).signal();
    TradingStyle type = signal.horizon() == null ? style(plan) : signal.horizon().style();
    DayTrade trade =
        follow(
            follower,
            i,
            bars.openTime(i),
            signal.direction(),
            type,
            "The AI's own plan",
            plan.summary() == null ? plan.reasoning() : plan.summary(),
            signal.levels().entry().doubleValue(),
            signal.levels().stop().doubleValue(),
            signal.levels().target1().doubleValue(),
            inside,
            atr);
    if (trade == null) {
      return false;
    }
    trades.add(trade);
    return true;
  }

  private boolean refuse(SetupJudgement plan, Instant at, String why) {
    missed.add(
        new DayResult.Missed(at, Words.trade(style(plan).name(), side(plan.direction())), why));
    return false;
  }

  /**
   * Follows a trade to its stop, its target or the newest price.
   *
   * @param follower walks the candles
   * @param i candle of the entry
   * @param openedAt when it was opened, epoch seconds
   * @param direction buy or sell
   * @param type kind of trade
   * @param strategy what it is based on
   * @param reason why it was opened
   * @param entry entry price
   * @param stop stop price
   * @param target target price
   * @param inside {@code true} when the entry came somewhere inside its candle
   * @param atr normal candle range, for slippage
   * @return the trade, or {@code null} without candles
   */
  static DayTrade follow(
      TradeFollower follower,
      int i,
      long openedAt,
      Direction direction,
      TradingStyle type,
      String strategy,
      String reason,
      double entry,
      double stop,
      double target,
      boolean inside,
      double atr) {
    TradeFollower.Followed f =
        follower.followToNow(
            i,
            direction.sign(),
            entry,
            Math.abs(entry - stop),
            Math.abs(target - entry),
            inside,
            atr);
    if (f == null) {
      return null;
    }
    boolean running = f.end() == TradeFollower.End.OPEN;
    return new DayTrade(
        type.name(),
        strategy,
        side(direction),
        reason,
        Instant.ofEpochSecond(openedAt),
        entry,
        stop,
        target,
        running ? null : Instant.ofEpochSecond(f.at()),
        f.exit(),
        f.end().name(),
        money(f.netR()),
        RISK);
  }

  /** A result in multiples of the risk, as money. */
  static BigDecimal money(double r) {
    return RISK.multiply(BigDecimal.valueOf(r)).setScale(2, RoundingMode.HALF_UP);
  }

  /** {@code BUY} or {@code SELL}. */
  static String side(Direction direction) {
    return direction == Direction.LONG ? "BUY" : "SELL";
  }

  private static TradingStyle style(SetupJudgement plan) {
    return plan.plan() == null || plan.plan().style() == null
        ? TradingStyle.SCALP
        : plan.plan().style();
  }

  /** A waiting trade as the judgement the live code makes of it when its price comes. */
  private static SetupJudgement asTrade(ReadyTrade idea) {
    return new SetupJudgement(
        true,
        idea.direction(),
        idea.setupType(),
        idea.conviction(),
        "",
        idea.reason(),
        List.of(),
        null,
        idea.plan());
  }
}
