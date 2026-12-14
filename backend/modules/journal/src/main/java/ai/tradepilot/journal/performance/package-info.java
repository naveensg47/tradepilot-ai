/**
 * Performance report and go-live readiness check (ADR-0055). {@link
 * ai.tradepilot.journal.performance.PerformanceCalculator} and {@link
 * ai.tradepilot.journal.performance.GoLiveGate} are pure functions over the closed trades, so they
 * are easy to test and to reason about; {@link
 * ai.tradepilot.journal.performance.JdbcPerformanceSource} is the only part that touches the
 * database.
 */
package ai.tradepilot.journal.performance;
