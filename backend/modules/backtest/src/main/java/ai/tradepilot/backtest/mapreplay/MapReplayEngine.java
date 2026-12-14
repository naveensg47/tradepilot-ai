package ai.tradepilot.backtest.mapreplay;

import ai.tradepilot.analysis.judge.ReadyTrade;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.backtest.research.engine.CostModel;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.signal.ailed.ArmedTrade;
import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Replays one trade-map idea on 1-minute candles (ADR-0063). A pure function.
 *
 * <p><b>Waiting for the trigger</b> uses the live rules of {@link ArmedTrade}: the trigger fires
 * when the price reaches it from the arming side, an idea whose price reaches the stop first is
 * dropped (only when armed on the safe side, ADR-0053), and a gap past the trigger by more than a
 * third of the way to TP1 is dropped as a chase (ADR-0061). The arming price is the open of the
 * first full minute after the idea was armed.
 *
 * <p><b>Inside a candle</b> the price is assumed to go open, low, high, close on an up candle and
 * open, high, low, close on a down candle; on each leg the level nearer the start is reached first.
 * A trigger reached inside a candle fills at the trigger; at the open, at the open.
 *
 * <p><b>Exits</b> are measured two ways after the backtest's costs (taker fee and slippage on the
 * entry, stops and time exits; maker fee on targets):
 *
 * <ul>
 *   <li>TP1 rule: everything at TP1 or the stop;
 *   <li>plan rule: half at TP1, the stop moves to the entry, the rest at TP2 (TP3, or TP1 when
 *       neither is set).
 * </ul>
 *
 * Before TP1 a trade still open after {@code timeStop} closes at that minute's close; any trade
 * still open after {@code maxHold} closes too. A trade whose candles run out first is {@link
 * ReplayOutcome#STILL_OPEN}.
 */
public final class MapReplayEngine {

  /** Length of one replay candle. */
  static final Duration MINUTE = Duration.ofMinutes(1);

  private MapReplayEngine() {}

  /**
   * Replays an idea.
   *
   * @param idea the stored idea
   * @param candles 1-minute candles of its instrument, oldest first, covering its time and enough
   *     after it for the exits
   * @param window how long it is watched for its trigger
   * @param costs fees and slippage
   * @param timeStop time before TP1 after which a trade closes
   * @param maxHold longest a trade is held
   * @return the result
   */
  public static ReplayResult replay(
      ReplayIdea idea,
      List<Candle> candles,
      ReplayWindow window,
      CostModel costs,
      Duration timeStop,
      Duration maxHold) {
    int start = firstAtOrAfter(candles, idea.createdAt());
    if (start >= candles.size()) {
      return result(idea, window, ReplayOutcome.NO_DATA, null);
    }
    ArmedTrade armed = armed(idea, candles.get(start).open().doubleValue());
    if (armed == null) {
      return result(idea, window, ReplayOutcome.NO_DATA, null);
    }
    Instant end = windowEnd(idea, window);
    for (int i = start; i < candles.size(); i++) {
      Candle c = candles.get(i);
      if (c.openTime().plus(MINUTE).isAfter(end)) {
        break;
      }
      double[] path = path(c);
      double open = path[0];
      if (armed.stoppedBy(open)) {
        return result(idea, window, ReplayOutcome.STOPPED_FIRST, null);
      }
      if (armed.triggeredBy(open)) {
        if (armed.chasedBy(open)) {
          return result(idea, window, ReplayOutcome.CHASED, null);
        }
        return trade(idea, window, candles, i, 0, open, costs, timeStop, maxHold);
      }
      for (int k = 1; k < path.length; k++) {
        double a = path[k - 1];
        double b = path[k];
        boolean stop = armed.stoppedBy(b);
        boolean trigger = armed.triggeredBy(b);
        if (stop && trigger) {
          boolean stopFirst = Math.abs(idea.stop() - a) < Math.abs(idea.trigger() - a);
          if (stopFirst) {
            return result(idea, window, ReplayOutcome.STOPPED_FIRST, null);
          }
          return trade(idea, window, candles, i, k, idea.trigger(), costs, timeStop, maxHold);
        }
        if (stop) {
          return result(idea, window, ReplayOutcome.STOPPED_FIRST, null);
        }
        if (trigger) {
          return trade(idea, window, candles, i, k, idea.trigger(), costs, timeStop, maxHold);
        }
      }
    }
    return result(idea, window, ReplayOutcome.NOT_TRIGGERED, null);
  }

  /**
   * Follows an entered trade to its exits.
   *
   * @param index candle of the entry
   * @param leg the path leg the entry happened on: 0 at the open, k between point k-1 and k
   * @param entry entry price
   */
  private static ReplayResult trade(
      ReplayIdea idea,
      ReplayWindow window,
      List<Candle> candles,
      int index,
      int leg,
      double entry,
      CostModel costs,
      Duration timeStop,
      Duration maxHold) {
    int sign = idea.direction().sign();
    double finalTarget =
        idea.target2() > 0 ? idea.target2() : idea.target3() > 0 ? idea.target3() : idea.target1();
    Instant entryAt = candles.get(index).openTime();
    Position tp1Rule = new Position(sign, entry, idea.stop(), idea.target1(), idea.target1());
    Position planRule = new Position(sign, entry, idea.stop(), idea.target1(), finalTarget);
    for (int i = index; i < candles.size(); i++) {
      Candle c = candles.get(i);
      double[] path = path(c);
      int from = i == index ? Math.max(leg, 1) : 1;
      double a = i == index && leg > 0 ? entry : path[from - 1];
      for (int k = from; k < path.length; k++) {
        tp1Rule.move(a, path[k], c.openTime());
        planRule.move(a, path[k], c.openTime());
        a = path[k];
      }
      Instant close = c.openTime().plus(MINUTE);
      tp1Rule.clock(close, path[3], entryAt, timeStop, maxHold);
      planRule.clock(close, path[3], entryAt, timeStop, maxHold);
      if (tp1Rule.done() && planRule.done()) {
        double risk = Math.abs(entry - idea.stop());
        double tp1Points = tp1Rule.netPoints(costs);
        double planPoints = planRule.netPoints(costs);
        return new ReplayResult(
            idea.id(),
            idea.symbol(),
            idea.setupType(),
            idea.conviction(),
            idea.liveEnd(),
            window,
            planPoints > 0 ? ReplayOutcome.WIN : ReplayOutcome.LOSS,
            entry,
            entryAt,
            planRule.closedAt,
            round(tp1Points / risk),
            round(planPoints / risk),
            round(tp1Points),
            round(planPoints));
      }
    }
    return new ReplayResult(
        idea.id(),
        idea.symbol(),
        idea.setupType(),
        idea.conviction(),
        idea.liveEnd(),
        window,
        ReplayOutcome.STILL_OPEN,
        entry,
        entryAt,
        null,
        null,
        null,
        null,
        null);
  }

  /**
   * The end of the watch for the trigger. As lived: an idea that fired is watched through its
   * firing minute; one that was replaced, expired or stopped, until then; to expiry: its own
   * expiry.
   */
  static Instant windowEnd(ReplayIdea idea, ReplayWindow window) {
    if (window == ReplayWindow.TO_EXPIRY || idea.closedAt() == null) {
      return idea.expiresAt();
    }
    return "FIRED".equals(idea.status()) ? idea.closedAt().plus(MINUTE) : idea.closedAt();
  }

  /** The live rules for the idea, or {@code null} when the stored idea is no longer valid. */
  private static ArmedTrade armed(ReplayIdea idea, double armingPrice) {
    try {
      ReadyTrade ready =
          new ReadyTrade(
              idea.direction(),
              SetupType.valueOf(idea.setupType()),
              idea.conviction(),
              idea.trigger(),
              idea.stop(),
              idea.target1(),
              idea.target2(),
              idea.target3(),
              (int) Duration.between(idea.createdAt(), idea.expiresAt()).toMinutes(),
              "");
      return new ArmedTrade(
          idea.id(),
          idea.symbol(),
          0L,
          ready,
          idea.conviction(),
          idea.atr(),
          armingPrice,
          idea.createdAt(),
          idea.expiresAt());
    } catch (IllegalArgumentException e) {
      return null;
    }
  }

  /** Index of the first candle opening at or after {@code t}; the size when none. */
  static int firstAtOrAfter(List<Candle> candles, Instant t) {
    int lo = 0;
    int hi = candles.size();
    while (lo < hi) {
      int mid = (lo + hi) >>> 1;
      if (candles.get(mid).openTime().isBefore(t)) {
        lo = mid + 1;
      } else {
        hi = mid;
      }
    }
    return lo;
  }

  /** The assumed price path inside a candle. */
  static double[] path(Candle c) {
    double o = c.open().doubleValue();
    double h = c.high().doubleValue();
    double l = c.low().doubleValue();
    double cl = c.close().doubleValue();
    return cl >= o ? new double[] {o, l, h, cl} : new double[] {o, h, l, cl};
  }

  /** A result without a trade. */
  private static ReplayResult result(
      ReplayIdea idea, ReplayWindow window, ReplayOutcome outcome, Double entry) {
    return new ReplayResult(
        idea.id(),
        idea.symbol(),
        idea.setupType(),
        idea.conviction(),
        idea.liveEnd(),
        window,
        outcome,
        entry,
        null,
        null,
        null,
        null,
        null,
        null);
  }

  /** Rounds to four decimals. */
  private static double round(double v) {
    return Math.round(v * 10_000) / 10_000.0;
  }

  /**
   * One exit rule's position: half at the first target, the rest at the final target (the same
   * price for the TP1 rule), with the stop moved to the entry once the first half is out.
   */
  private static final class Position {
    private final int sign;
    private final double entry;
    private final double target1;
    private final double finalTarget;
    private double stop;
    private boolean firstOut;
    private double firstExit;
    private boolean done;
    private double secondExit;
    private boolean secondMaker;
    private Instant closedAt;

    Position(int sign, double entry, double stop, double target1, double finalTarget) {
      this.sign = sign;
      this.entry = entry;
      this.stop = stop;
      this.target1 = target1;
      this.finalTarget = finalTarget;
    }

    boolean done() {
      return done;
    }

    /** Moves the price along one leg from {@code a} to {@code b}. */
    void move(double a, double b, Instant at) {
      if (done) {
        return;
      }
      if (!firstOut) {
        boolean stopHit = (stop - b) * sign >= 0;
        boolean targetHit = (b - target1) * sign >= 0;
        if (stopHit && (!targetHit || Math.abs(stop - a) <= Math.abs(target1 - a))) {
          exitAll(stop, false, at);
          return;
        }
        if (!targetHit) {
          return;
        }
        firstOut = true;
        firstExit = target1;
        stop = entry;
        if ((finalTarget - target1) * sign <= 0) {
          finish(target1, true, at);
          return;
        }
        a = target1;
      }
      boolean stopHit = (stop - b) * sign >= 0;
      boolean targetHit = (b - finalTarget) * sign >= 0;
      if (stopHit && (!targetHit || Math.abs(stop - a) <= Math.abs(finalTarget - a))) {
        finish(stop, false, at);
      } else if (targetHit) {
        finish(finalTarget, true, at);
      }
    }

    /** Applies the time stop and the longest hold at a candle's close. */
    void clock(Instant close, double price, Instant entryAt, Duration timeStop, Duration maxHold) {
      if (done) {
        return;
      }
      boolean timeUp = !firstOut && !close.isBefore(entryAt.plus(timeStop));
      if (timeUp || !close.isBefore(entryAt.plus(maxHold))) {
        if (firstOut) {
          finish(price, false, close);
        } else {
          exitAll(price, false, close);
        }
      }
    }

    private void exitAll(double price, boolean maker, Instant at) {
      firstOut = true;
      firstExit = Double.NaN;
      finish(price, maker, at);
    }

    private void finish(double price, boolean maker, Instant at) {
      secondExit = price;
      secondMaker = maker;
      done = true;
      closedAt = at;
    }

    /** Result per unit in points after costs. */
    double netPoints(CostModel costs) {
      double entryCost = costs.fee(entry, false) + costs.slippagePoints();
      double secondCost =
          costs.fee(secondExit, secondMaker) + (secondMaker ? 0 : costs.slippagePoints());
      double second = (secondExit - entry) * sign - secondCost;
      if (Double.isNaN(firstExit)) {
        return second - entryCost;
      }
      double first = (firstExit - entry) * sign - costs.fee(firstExit, true);
      return 0.5 * first + 0.5 * second - entryCost;
    }
  }
}
