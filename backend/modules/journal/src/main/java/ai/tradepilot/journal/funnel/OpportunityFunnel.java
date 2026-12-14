package ai.tradepilot.journal.funnel;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * The opportunity funnel of a period (ADR-0063). Steps are counted on their own, so a read that
 * entered at once appears under signals without a trade-map idea; the steps are not strictly
 * nested.
 *
 * @param since start of the period, or {@code null} for all time
 * @param steps the counts at each step, in order
 * @param ideaEnds how trade-map ideas ended
 * @param firedButSkipped why ideas that reached their trigger did not become a signal
 * @param readSkips why reads did not trade, most frequent first
 * @param vetoes why the pre-trade check refused signals, most frequent first
 */
public record OpportunityFunnel(
    Instant since,
    List<Step> steps,
    List<Count> ideaEnds,
    List<Count> firedButSkipped,
    List<Count> readSkips,
    List<Count> vetoes) {

  /** Copies the lists. */
  public OpportunityFunnel {
    steps = List.copyOf(steps);
    ideaEnds = List.copyOf(ideaEnds);
    firedButSkipped = List.copyOf(firedButSkipped);
    readSkips = List.copyOf(readSkips);
    vetoes = List.copyOf(vetoes);
  }

  /**
   * One step.
   *
   * @param key machine key, for example {@code IDEAS}
   * @param label plain-language name
   * @param total count over every instrument
   * @param bySymbol count per instrument
   */
  public record Step(String key, String label, int total, Map<String, Integer> bySymbol) {

    /** Copies the map. */
    public Step {
      bySymbol = Map.copyOf(bySymbol);
    }
  }

  /**
   * A reason or an end state with its count.
   *
   * @param key machine key (a status, skip reason or veto code)
   * @param count how many
   */
  public record Count(String key, int count) {}
}
