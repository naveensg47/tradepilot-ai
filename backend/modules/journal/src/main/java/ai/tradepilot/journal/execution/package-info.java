/**
 * Execution quality report (ADR-0063, Phase A): how well the autopilot's orders turned plans into
 * fills. {@link ai.tradepilot.journal.execution.ExecutionQualityCalculator} is a pure function over
 * the account's trades; {@link ai.tradepilot.journal.execution.JdbcExecutionSource} is the only part
 * that touches the database, and it only reads.
 */
package ai.tradepilot.journal.execution;
