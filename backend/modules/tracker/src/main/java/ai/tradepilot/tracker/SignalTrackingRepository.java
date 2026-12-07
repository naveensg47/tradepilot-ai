package ai.tradepilot.tracker;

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
}
