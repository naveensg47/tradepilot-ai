package ai.tradepilot.backtest.forward;

import ai.tradepilot.backtest.forward.ForwardModel.Outcome;
import ai.tradepilot.backtest.forward.ForwardModel.Result;
import java.util.*;

/** Diagnostic comparisons on the trial's exact pairs. No re-ranking or gate inputs. */
public record SelectionAttribution(List<Group> routes, List<Group> alternatives) {
  public record Group(
      String choice,
      String reference,
      String reason,
      int slots,
      int observations,
      int unavailable,
      int better,
      int worse,
      int skippedWins,
      int avoidedLosses,
      double netDelta,
      double stressedDelta) {}

  private record Key(String choice, String reference, String reason, int slots) {}

  private static class Counts {
    int observations, unavailable, better, worse, skippedWins, avoidedLosses;
    double netDelta, stressedDelta;

    void compare(Result chosen, Result reference) {
      if (reference == null) {
        unavailable++;
        return;
      }
      observations++;
      netDelta += chosen.net() - reference.net();
      stressedDelta += chosen.stressed() - reference.stressed();
      if (chosen.net() > reference.net()) better++;
      if (chosen.net() < reference.net()) worse++;
      if (chosen.side() == 0 && reference.side() != 0) {
        if (reference.net() > 0) skippedWins++;
        if (reference.net() < 0) avoidedLosses++;
      }
    }

    Group finish(Key key) {
      return new Group(
          key.choice(),
          key.reference(),
          key.reason(),
          key.slots(),
          observations,
          unavailable,
          better,
          worse,
          skippedWins,
          avoidedLosses,
          netDelta,
          stressedDelta);
    }
  }

  static final class Builder {
    private final Map<Key, Counts> routes = new LinkedHashMap<>();
    private final Map<Key, Counts> alternatives = new LinkedHashMap<>();

    void add(ShadowSelection selection, Outcome outcome, Result chosen) {
      String choice = selection.choice();
      boolean delayed = choice.equals("RECHECK");
      String state =
          delayed
              ? outcome.recheck().state()
              : choice.equals("WATCH")
                  ? Boolean.TRUE.equals(outcome.watchConfirmed()) ? "CONFIRMED" : "EXPIRED"
                  : choice.equals("PASS") ? "ABSTAINED" : "IMMEDIATE";
      int slots = delayed ? outcome.recheck().slots() : 0;
      routes
          .computeIfAbsent(new Key(choice, "SWEEP", state, slots), k -> new Counts())
          .compare(chosen, outcome.technical());

      // Several alternatives can share a single entry. Never pool these as independent slots.
      for (var candidate : selection.ranked()) {
        if (candidate.role().equals(choice)) continue;
        String reason = candidate.reason().equals("ELIGIBLE") ? "OUTRANKED" : candidate.reason();
        var key = new Key(choice, candidate.role(), reason, 0);
        alternatives
            .computeIfAbsent(key, k -> new Counts())
            .compare(chosen, ShadowSelection.result(candidate.role(), outcome));
      }
    }

    SelectionAttribution finish() {
      return new SelectionAttribution(groups(routes), groups(alternatives));
    }

    private List<Group> groups(Map<Key, Counts> map) {
      return map.entrySet().stream()
          .map(e -> e.getValue().finish(e.getKey()))
          .sorted(Comparator.comparingInt(Group::observations).reversed())
          .toList();
    }
  }
}
