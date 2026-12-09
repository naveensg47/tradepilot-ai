/**
 * Backtest (Phase 3a, ADR-0027): replays stored candles through the same rules the autopilot uses
 * and reports what would have happened, after fees.
 *
 * <p>{@link ai.tradepilot.backtest.engine.BacktestEngine} is the replay itself, pure apart from the
 * indicator and regime calculators; {@link ai.tradepilot.backtest.strategy.StrategyConfig} is the
 * set of rules a run used, saved once per distinct set as a strategy version; {@link
 * ai.tradepilot.backtest.BacktestService} loads candles and settings, runs the engine and stores
 * the result. No AI call is ever made here: setups come from code rules or from the AI's recorded
 * signals.
 */
package ai.tradepilot.backtest;
