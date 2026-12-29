package ai.tradepilot.tracker;

import ai.tradepilot.signal.decision.SignalTracking;

/**
 * An idea from before ADR-0170 that is still to be scored once more.
 *
 * <p><b>Table {@code signal_recheck}</b> (Flyway V82). Why it exists: ideas used to be followed on
 * testnet prices and lost what happened while the app was off. The table lists the ideas from that
 * time and keeps the first result of each one that was corrected.
 *
 * @param fresh the idea as it was when created, nothing applied yet
 * @param stored the result recorded so far
 */
public record Recheck(TrackedSignal fresh, SignalTracking stored) {}
