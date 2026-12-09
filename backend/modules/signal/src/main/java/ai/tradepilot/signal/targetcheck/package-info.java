/**
 * The target check (ADR-0025): how often past setups moved a trader's own target in points (for
 * example +200 on BTC, +8 on gold) before hitting the code's stop-loss. It replays stored candles
 * only, never calls the AI, and changes no trading behaviour.
 */
package ai.tradepilot.signal.targetcheck;
