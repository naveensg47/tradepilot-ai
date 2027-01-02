package ai.tradepilot.indexes;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

/**
 * The calls and puts of a past day, every five minutes (ADR-0213). All prices are estimated.
 *
 * @param expiry last trading day of these options
 * @param strikes strikes, lowest first
 * @param before prices at the end of the day before, or {@code null} when that day is not loaded
 * @param steps the day, oldest first
 */
public record PastChain(LocalDate expiry, List<Integer> strikes, Step before, List<Step> steps) {

  /** Copies the lists. */
  public PastChain {
    strikes = List.copyOf(strikes);
    steps = List.copyOf(steps);
  }

  /**
   * All prices at one moment, in the order of the strikes.
   *
   * @param at when they were known
   * @param spot index price
   * @param calls a price per strike
   * @param puts a price per strike
   */
  public record Step(Instant at, double spot, List<Double> calls, List<Double> puts) {}
}
