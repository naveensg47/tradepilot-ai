package ai.tradepilot.signal.decision;

/**
 * Why a candle close produced no signal. Skipping is a decision (HLD design principles), so each
 * skip is stored with one of these reasons plus a detail text.
 */
public enum SkipReason {
  /** Too few stored candles to compute the indicators. */
  INSUFFICIENT_HISTORY,
  /** The regime classifier labelled the market chaotic: stay out, no AI call. */
  REGIME_CHAOTIC,
  /** No valid AI verdict (no key, budget used, error, refusal, invalid answer). */
  AI_UNAVAILABLE,
  /** The AI saw no setup worth taking. */
  NO_SETUP,
  /** The AI's conviction was below the minimum. */
  LOW_CONVICTION,
  /** The direction fought a trending regime. */
  COUNTER_TREND,
  /** Not enough room to the opposing swing level for the risk taken. */
  LOW_REWARD_TO_RISK,
  /** Even one contract would risk more than the per-trade budget. */
  SIZE_TOO_SMALL,
  /** The instrument's contract specification could not be loaded. */
  INSTRUMENT_UNAVAILABLE
}
