package ai.tradepilot.indexes;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;

/**
 * One suggested trade and what became of it on paper.
 *
 * @param id database id, or {@code null} before it is stored
 * @param market key of the index
 * @param signalDay day whose close started it
 * @param side buy or sell
 * @param state how far it is
 * @param stopPoints points between entry and stop
 * @param targetPoints points between entry and target
 * @param lotSize units in one futures lot when it was suggested, so later changes leave it alone
 * @param entryDay day it started, or {@code null} while it waits
 * @param entry opening price of that day, or {@code null} while it waits
 * @param exitDay day it ended, or {@code null}
 * @param exit price it ended at, or {@code null}
 * @param costPoints estimated charges, slippage and futures premium in points, or {@code null}
 *     until it ends
 * @param createdAt when it was suggested
 */
public record IndexSuggestion(
    Long id,
    String market,
    LocalDate signalDay,
    Side side,
    State state,
    BigDecimal stopPoints,
    BigDecimal targetPoints,
    int lotSize,
    LocalDate entryDay,
    BigDecimal entry,
    LocalDate exitDay,
    BigDecimal exit,
    BigDecimal costPoints,
    Instant createdAt) {

  private static final int DAYS_PER_YEAR = 365;
  private static final BigDecimal PERCENT = BigDecimal.valueOf(100);

  /** How far a suggestion is. Stored by name. */
  public enum State {
    /** Starts when the market next opens. */
    WAITING,
    /** Started; neither stop nor target reached. */
    RUNNING,
    /** Ended at its target. */
    TARGET,
    /** Ended at its stop. */
    STOPPED;

    /**
     * @return whether it can still change
     */
    public boolean live() {
      return this == WAITING || this == RUNNING;
    }
  }

  /**
   * @return stop price, or {@code null} while it waits
   */
  public BigDecimal stop() {
    return entry == null ? null : side.ahead(entry, stopPoints.negate());
  }

  /**
   * @return target price, or {@code null} while it waits
   */
  public BigDecimal target() {
    return entry == null ? null : side.ahead(entry, targetPoints);
  }

  /**
   * @return points won or lost after costs, or {@code null} until it ends
   */
  public BigDecimal netPoints() {
    return exit == null ? null : side.gain(entry, exit).subtract(costPoints);
  }

  /**
   * Applies one day of prices: starts a waiting suggestion at the open, then checks stop and
   * target. When one day reaches both, the stop counts, because a day's prices do not say which
   * came first. A later day that opens beyond the stop ends at that worse open.
   *
   * @param day prices of a day after the signal day; may still be trading
   * @param settings cost assumptions
   * @return the suggestion after that day
   */
  IndexSuggestion after(DayBar day, IndexSettings settings) {
    if (!state.live() || !day.day().isAfter(signalDay)) {
      return this;
    }
    if (state == State.WAITING) {
      return with(State.RUNNING, day.day(), day.open(), null, null, null).after(day, settings);
    }
    if (day.day().isBefore(entryDay)) {
      return this;
    }
    BigDecimal worst = side == Side.BUY ? day.low() : day.high();
    BigDecimal best = side == Side.BUY ? day.high() : day.low();
    if (side.gain(stop(), worst).signum() <= 0) {
      BigDecimal price = side.gain(stop(), day.open()).signum() < 0 ? day.open() : stop();
      return ended(State.STOPPED, day.day(), price, settings);
    }
    if (side.gain(target(), best).signum() >= 0) {
      BigDecimal price = side.gain(target(), day.open()).signum() > 0 ? day.open() : target();
      return ended(State.TARGET, day.day(), price, settings);
    }
    return this;
  }

  /** The suggestion after it ended, with its costs. */
  private IndexSuggestion ended(
      State state, LocalDate day, BigDecimal price, IndexSettings settings) {
    BigDecimal held = BigDecimal.valueOf(day.toEpochDay() - entryDay.toEpochDay());
    BigDecimal premiumPct =
        settings
            .premiumPctPerYear()
            .multiply(held)
            .divide(BigDecimal.valueOf(DAYS_PER_YEAR), 6, RoundingMode.HALF_UP);
    BigDecimal pct =
        side == Side.BUY
            ? settings.costPct().add(premiumPct)
            : settings.costPct().subtract(premiumPct);
    BigDecimal costs = entry.multiply(pct).divide(PERCENT, 2, RoundingMode.HALF_UP);
    return with(state, entryDay, entry, day, price, costs);
  }

  /** A copy with another progress. */
  private IndexSuggestion with(
      State state,
      LocalDate entryDay,
      BigDecimal entry,
      LocalDate exitDay,
      BigDecimal exit,
      BigDecimal costPoints) {
    return new IndexSuggestion(
        id,
        market,
        signalDay,
        side,
        state,
        stopPoints,
        targetPoints,
        lotSize,
        entryDay,
        entry,
        exitDay,
        exit,
        costPoints,
        createdAt);
  }
}
