/**
 * The after-the-news setup (ADR-0078): after a high-impact release, the first 5 minute candle is
 * the spike; once it has closed, code watches for the follow-through beyond the spike or a full
 * reversal of it, and asks the AI to read the market at once with the suggested plan.
 */
package ai.tradepilot.signal.afternews;
