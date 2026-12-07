/**
 * Analysis: turns stored candles and market context into a judgement about the market.
 *
 * <ul>
 *   <li>{@code indicator}: technical indicators computed with ta4j.
 *   <li>{@code regime}: labels the market trending, ranging or chaotic, by code (ADR-0015).
 *   <li>{@code judge}: the AI setup judge port and its Claude adapter. The AI judges direction and
 *       quality; it never sets prices or size (ADR-0014).
 * </ul>
 *
 * <p>This module stores nothing and places nothing. The {@code signal} module orchestrates it and
 * records every outcome.
 */
package ai.tradepilot.analysis;
