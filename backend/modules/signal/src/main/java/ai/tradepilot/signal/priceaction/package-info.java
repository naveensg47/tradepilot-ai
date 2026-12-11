/**
 * Price action in the autopilot (ADR-0035): {@link
 * ai.tradepilot.signal.priceaction.PriceActionAnalyst} reads the chart of the style's candle size
 * with {@link ai.tradepilot.analysis.priceaction.PriceActionReader} plus the structure of one
 * bigger size, and {@link ai.tradepilot.signal.priceaction.PriceActionSnapshot} is what is stored
 * with the decision and shown to the AI.
 */
package ai.tradepilot.signal.priceaction;
