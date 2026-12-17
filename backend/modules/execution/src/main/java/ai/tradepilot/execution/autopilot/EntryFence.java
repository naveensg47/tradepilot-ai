package ai.tradepilot.execution.autopilot;

import java.util.Optional;

/**
 * The last check of an approved entry, run right before its order is sized and sent (IR-14,
 * ADR-0077). The pre-trade check supplies it, so the order placer does not need to know the
 * discipline rules.
 */
@FunctionalInterface
public interface EntryFence {

  /** A fence that never blocks, for callers without a pre-trade check. */
  EntryFence NONE = Optional::empty;

  /**
   * @return why the order must not be sent now, or empty when the approval still holds
   */
  Optional<String> blocker();
}
