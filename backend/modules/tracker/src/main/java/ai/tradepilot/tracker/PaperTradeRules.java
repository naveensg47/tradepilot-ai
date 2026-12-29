package ai.tradepilot.tracker;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.signal.decision.SignalStatus;
import ai.tradepilot.signal.decision.SignalTracking;
import ai.tradepilot.signal.levels.TradeLevels;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * The paper-trade rules of the tracker, as pure functions: same input, same output, no clock, no
 * database. That makes every rule easy to test and lets live ticks and candle replay share them.
 *
 * <ol>
 *   <li><b>Entry.</b> A signal is a limit order at its entry price. It becomes {@code ACTIVE} when
 *       the price trades at the entry or better (at or below it for a long, at or above it for a
 *       short) before the entry deadline, otherwise it {@code EXPIRED}s.
 *   <li><b>Stop.</b> An active trade that touches the stop is {@code STOPPED} at -1R. The stop does
 *       not move here: break-even and trailing belong to the autopilot's trade manager (Phase 2c),
 *       while the tracker measures the plan as it was made.
 *   <li><b>Targets.</b> Reaching target 1 or 2 is recorded; target 3 ends the trade at about +3R.
 *   <li><b>Time stop.</b> After the maximum holding time the trade is closed at the price seen.
 * </ol>
 *
 * <p>R is the move divided by the planned risk per unit, kept to six decimals (R09): two decimals
 * lost up to half a cent of R per trade, which paper money (R times balance times risk %) and
 * points (R times risk) then multiplied. Screens round for display. The assumptions are listed in
 * {@code PaperAssumptions}.
 */
public final class PaperTradeRules {

  private static final int R_SCALE = 6;

  /** Not instantiable: static rules only. */
  private PaperTradeRules() {}

  /**
   * The result of applying prices: the new signal state and the steps that happened.
   *
   * @param signal the signal after the prices
   * @param events steps in the order they happened (empty when nothing changed state)
   */
  public record Progress(TrackedSignal signal, List<SignalEvent> events) {

    /**
     * @return true when the state changed and must be stored
     */
    public boolean changed() {
      return !events.isEmpty();
    }
  }

  /**
   * Applies one price to a signal.
   *
   * @param signal current state
   * @param price traded price
   * @param at time of the price
   * @param source live or candle replay
   * @param settings entry window and time stop
   * @return the new state and the steps taken
   */
  public static Progress onPrice(
      TrackedSignal signal,
      BigDecimal price,
      Instant at,
      PriceSource source,
      TrackerSettings settings) {
    List<SignalEvent> events = new ArrayList<>();
    TrackedSignal next = apply(signal, price, at, source, settings, events);
    return new Progress(next, List.copyOf(events));
  }

  /**
   * Replays one candle as four prices: open, the extreme against the trade, the extreme in its
   * favour, then close. Testing the adverse extreme first is deliberately pessimistic: inside one
   * candle we cannot know whether the stop or the target came first, so the tracker assumes the
   * stop did.
   *
   * @param signal current state
   * @param candle a candle, closed or still forming
   * @param until when the candle was read; no step of a forming candle is dated later
   * @param settings entry window and time stop
   * @return the new state and the steps taken
   */
  public static Progress onCandle(
      TrackedSignal signal, Candle candle, Instant until, TrackerSettings settings) {
    boolean isLong = signal.direction() == Direction.LONG;
    Duration length = candle.timeframe().duration();
    Instant open = candle.openTime();
    Instant middle = earlier(open.plus(length.dividedBy(2)), until);
    Instant last = earlier(open.plus(length).minusMillis(1), until);
    BigDecimal adverse = isLong ? candle.low() : candle.high();
    BigDecimal favourable = isLong ? candle.high() : candle.low();
    List<SignalEvent> events = new ArrayList<>();
    TrackedSignal next = signal;
    next = apply(next, candle.open(), open, PriceSource.CANDLE_REPLAY, settings, events);
    next = apply(next, adverse, middle, PriceSource.CANDLE_REPLAY, settings, events);
    next = apply(next, favourable, middle, PriceSource.CANDLE_REPLAY, settings, events);
    next = apply(next, candle.close(), last, PriceSource.CANDLE_REPLAY, settings, events);
    return new Progress(next, List.copyOf(events));
  }

  /** The earlier of two moments. */
  private static Instant earlier(Instant a, Instant b) {
    return a.isBefore(b) ? a : b;
  }

  /** Applies one price, adding any steps to {@code events}. */
  private static TrackedSignal apply(
      TrackedSignal signal,
      BigDecimal price,
      Instant at,
      PriceSource source,
      TrackerSettings settings,
      List<SignalEvent> events) {
    SignalTracking t = signal.tracking();
    // Restart catch-up can include the candle containing the last recorded event.
    if (!t.status().isOpen()
        || at.isBefore(signal.signalTime())
        || at.isBefore(signal.checkedUntil())
        || (t.activatedAt() != null && at.isBefore(t.activatedAt()))) {
      return signal;
    }
    if (t.status() == SignalStatus.NEW) {
      Instant deadline = signal.entryDeadline(settings);
      if (at.isAfter(deadline)) {
        events.add(new SignalEvent(SignalEventType.EXPIRED, price, deadline, source));
        return signal.with(closed(t, SignalStatus.EXPIRED, deadline, null, BigDecimal.ZERO), at);
      }
      if (!reachedEntry(signal, price)) {
        return signal.with(t, at);
      }
      BigDecimal entry = signal.levels().entry();
      events.add(new SignalEvent(SignalEventType.ACTIVATED, entry, at, source));
      t =
          new SignalTracking(
              SignalStatus.ACTIVE, 0, at, null, null, null, BigDecimal.ZERO, BigDecimal.ZERO);
    }
    return applyActive(signal, t, price, at, source, settings, events);
  }

  /** Follows an active trade: excursions, time stop, stop and targets. */
  private static TrackedSignal applyActive(
      TrackedSignal signal,
      SignalTracking t,
      BigDecimal price,
      Instant at,
      PriceSource source,
      TrackerSettings settings,
      List<SignalEvent> events) {
    TradeLevels levels = signal.levels();
    Instant timeStop = signal.timeStop(settings);
    if (at.isAfter(timeStop)) {
      events.add(new SignalEvent(SignalEventType.TIMED_OUT, price, timeStop, source));
      return signal.with(closed(t, SignalStatus.TIMED_OUT, timeStop, price, r(signal, price)), at);
    }
    BigDecimal moveR = r(signal, price);
    t =
        new SignalTracking(
            t.status(),
            t.bestTarget(),
            t.activatedAt(),
            null,
            null,
            null,
            t.maxFavourableR().max(moveR),
            t.maxAdverseR().min(moveR));
    if (beyond(signal, levels.stop(), price, false)) {
      events.add(new SignalEvent(SignalEventType.STOPPED, levels.stop(), at, source));
      return signal.with(
          closed(t, SignalStatus.STOPPED, at, levels.stop(), r(signal, levels.stop())), at);
    }
    BigDecimal[] targets = {levels.target1(), levels.target2(), levels.target3()};
    int best = t.bestTarget();
    while (best < 3 && beyond(signal, targets[best], price, true)) {
      best++;
      events.add(new SignalEvent(targetEvent(best), targets[best - 1], at, source));
    }
    t =
        new SignalTracking(
            t.status(),
            best,
            t.activatedAt(),
            null,
            null,
            null,
            t.maxFavourableR(),
            t.maxAdverseR());
    if (best == 3) {
      return signal.with(
          closed(t, SignalStatus.TARGET_HIT, at, levels.target3(), r(signal, levels.target3())),
          at);
    }
    return signal.with(t, at);
  }

  /** A limit entry fills when the price trades at the entry or better. */
  private static boolean reachedEntry(TrackedSignal signal, BigDecimal price) {
    int cmp = price.compareTo(signal.levels().entry());
    return signal.direction() == Direction.LONG ? cmp <= 0 : cmp >= 0;
  }

  /**
   * True when the price is at or beyond a level: in the trade's favour for a target, against it for
   * the stop.
   */
  private static boolean beyond(
      TrackedSignal signal, BigDecimal level, BigDecimal price, boolean favourable) {
    int cmp = price.compareTo(level);
    boolean up = (signal.direction() == Direction.LONG) == favourable;
    return up ? cmp >= 0 : cmp <= 0;
  }

  /** The move from entry to a price in R, positive in the trade's favour. */
  static BigDecimal r(TrackedSignal signal, BigDecimal price) {
    TradeLevels levels = signal.levels();
    BigDecimal move =
        price.subtract(levels.entry()).multiply(BigDecimal.valueOf(signal.direction().sign()));
    return move.divide(levels.riskPerUnit(), R_SCALE, RoundingMode.HALF_UP);
  }

  /** The tracking state of a closed paper trade. */
  private static SignalTracking closed(
      SignalTracking t, SignalStatus status, Instant at, BigDecimal exit, BigDecimal resultR) {
    return new SignalTracking(
        status,
        t.bestTarget(),
        t.activatedAt(),
        at,
        exit,
        resultR,
        t.maxFavourableR(),
        t.maxAdverseR());
  }

  /** The event for reaching target 1, 2 or 3. */
  private static SignalEventType targetEvent(int target) {
    return switch (target) {
      case 1 -> SignalEventType.TARGET1;
      case 2 -> SignalEventType.TARGET2;
      default -> SignalEventType.TARGET3;
    };
  }
}
