/**
 * Tracker: follows every signal as a paper trade on live prices, from entry through targets, stop
 * or time stop, and records each step (ADR-0019).
 *
 * <p>{@link ai.tradepilot.tracker.PaperTradeRules} holds the rules as pure functions; {@link
 * ai.tradepilot.tracker.SignalTracker} applies them to live ticks and, after downtime, to stored
 * candles; {@link ai.tradepilot.tracker.SignalTrackingRepository} stores the progress. No order is
 * placed here: from Phase 2c the autopilot trades, and the tracker keeps measuring the plan.
 */
package ai.tradepilot.tracker;
