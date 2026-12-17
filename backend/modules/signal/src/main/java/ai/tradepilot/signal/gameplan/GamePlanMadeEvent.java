package ai.tradepilot.signal.gameplan;

/**
 * Published when a game plan is made (ADR-0080), so the notification module can send it without the
 * signal module knowing about Telegram.
 *
 * @param plan the plan
 * @param scheduled {@code true} for the morning plan, {@code false} when the trader asked for one
 */
public record GamePlanMadeEvent(GamePlan plan, boolean scheduled) {}
