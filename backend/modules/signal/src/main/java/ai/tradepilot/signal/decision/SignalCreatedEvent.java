package ai.tradepilot.signal.decision;

/**
 * Published when a decision produced a trade plan. In Phase 2c the autopilot listens to this event
 * and, after the discipline checks, sends the bracket order (entry with its stop-loss) to the
 * exchange <b>at once</b>, in the same flow: no queue, no batching, no delay (Naveen, 2026-12-07;
 * ADR-0016).
 *
 * @param decision the stored decision carrying the signal
 */
public record SignalCreatedEvent(Decision decision) {}
