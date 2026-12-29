/**
 * Multi-day breakouts (ADR-0130, ADR-0145): a fixed rule, without the AI, that joins a move out of
 * the 5-day range on 1 hour candles and sends it through the same checks and orders as every other
 * trade.
 */
package ai.tradepilot.signal.multiday;
