package ai.tradepilot.tracker;

import java.time.Instant;
import java.util.List;

/** Storage port for the tracker: open signals in, progress out. */
public interface SignalTrackingRepository {

  /**
   * Loads every signal the tracker still follows ({@code NEW} or {@code ACTIVE}), with the time of
   * its latest stored step as {@code checkedUntil} so candle replay knows where to start.
   *
   * @return open signals, oldest first
   */
  List<TrackedSignal> findOpen();

  /**
   * Stores a step: the new state on the {@code signal} row and the events in {@code signal_event},
   * in one transaction.
   *
   * @param progress the new state and the steps that led to it
   */
  void save(PaperTradeRules.Progress progress);

  /**
   * Loads the stored steps of one signal.
   *
   * @param decisionId id of the decision that created the signal
   * @return its events, oldest first
   */
  List<SignalEvent> findEvents(long decisionId);

  /**
   * Closed ideas from before ADR-0170 that were not scored again yet, oldest first.
   *
   * @param limit most to return
   * @return the ideas, each as created and with its recorded result
   */
  List<Recheck> findToRecheck(int limit);

  /**
   * Notes that an idea was scored again and its result stands.
   *
   * @param decisionId the decision that created the signal
   * @param at when
   */
  void markRechecked(long decisionId, Instant at);

  /**
   * Replaces a wrong result and its steps, keeping the first ones in {@code signal_recheck}, in one
   * transaction.
   *
   * @param progress the right end state and every step to it
   * @param at when it was scored again
   */
  void correct(PaperTradeRules.Progress progress, Instant at);
}
