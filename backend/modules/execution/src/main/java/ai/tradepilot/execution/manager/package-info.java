/**
 * The trade manager (Phase 2c part 2, ADR-0026): runs each open real trade to its exit. Partial
 * exit at target 1 with the stop moved to break-even, an ATR trailing stop after that, a time stop
 * when target 1 never comes, an early exit when the AI turns the other way, and a close by hand.
 * Stops only ever move in the trade's favour; the stop-loss stays on the exchange throughout.
 */
package ai.tradepilot.execution.manager;
