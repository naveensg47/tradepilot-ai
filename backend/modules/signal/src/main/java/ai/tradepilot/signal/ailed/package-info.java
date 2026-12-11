/**
 * The AI's own read of the market (ADR-0037): when code finds no setup, the AI still looks at the
 * chart, the levels and the news at a steady pace and may plan a trade itself, with its own stop
 * and three targets. {@link ai.tradepilot.signal.ailed.AiLedRead} decides when to ask and writes
 * the trader's limits for the AI; {@link ai.tradepilot.signal.decision.SetupEvaluator} checks the
 * AI's prices.
 */
package ai.tradepilot.signal.ailed;
