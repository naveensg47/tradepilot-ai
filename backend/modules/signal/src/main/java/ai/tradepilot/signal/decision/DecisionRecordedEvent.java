package ai.tradepilot.signal.decision;

/**
 * Published after every stored decision, taken or skipped, for live feeds such as the Autopilot
 * page (Phase 2c).
 *
 * @param decision the stored decision, with its id
 */
public record DecisionRecordedEvent(Decision decision) {}
