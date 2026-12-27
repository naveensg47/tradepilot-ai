package ai.tradepilot.signal.decision;

/**
 * Why a candle close produced no signal. Skipping is a decision (HLD design principles), so each
 * skip is stored with one of these reasons plus a detail text.
 */
public enum SkipReason {
  /**
   * The instrument's underlying market is closed (gold at the weekend): its perpetual still trades
   * but thinly and without real price discovery, so no AI call and no trade (ADR-0029).
   */
  MARKET_CLOSED,
  /** Too few stored candles to compute the indicators. */
  INSUFFICIENT_HISTORY,
  /** The regime classifier labelled the market chaotic: stay out, no AI call. */
  REGIME_CHAOTIC,
  /**
   * Outside the busy hours (London and New York) for a style that waits for them, so no AI call and
   * no trade: "Market is quiet right now" (ADR-0033).
   */
  MARKET_QUIET,
  /**
   * The trade went against the big picture (the 1 hour and 4 hour trends), or the big picture was
   * mixed, for a style that only trades with it; no AI call (ADR-0033).
   */
  BIG_PICTURE_DISAGREES,
  /** No valid AI verdict (no key, budget used, error, refusal, invalid answer). */
  AI_UNAVAILABLE,
  /**
   * Code rules found no candidate setup for the trader's style, so the AI was not asked (ADR-0029:
   * code prefilter, saves the AI budget).
   */
  NO_CODE_SETUP,
  /** The AI saw no setup worth taking, or rejected the code candidate. */
  NO_SETUP,
  /** The AI's conviction was below the minimum. */
  LOW_CONVICTION,
  /** The direction fought a trending regime. */
  COUNTER_TREND,
  /** Not enough reward (to the target or the nearest barrier) for the risk taken. */
  LOW_REWARD_TO_RISK,
  /**
   * Even the furthest target is too close to pay the round-trip trading costs with something left
   * over (ADR-0044).
   */
  TARGET_BELOW_COSTS,
  /** Even one contract would risk more than the per-trade budget. */
  SIZE_TOO_SMALL,
  /** The instrument's contract specification could not be loaded. */
  INSTRUMENT_UNAVAILABLE,
  /**
   * The adopted regime playbook has no strategy for the current kind of market (for example
   * sideways), so the autopilot stands aside; no AI call (ADR-0032). Kept for older rows: since
   * ADR-0136 a playbook that stands aside stores nothing.
   */
  PLAYBOOK_STANDS_ASIDE,
  /**
   * The other side clearly controls the real market's trading right now (for example sellers have
   * 60% or more of the last 3 minutes' volume for a buy), so the entry waits (ADR-0079).
   */
  ORDER_FLOW_AGAINST,
  /**
   * The close was seen too long after the candle ended (after a restart, an outage or a slow
   * exchange), so its prices are old: no AI call and no ready trades from it (R08, ADR-0081).
   */
  LATE_CLOSE,
  /**
   * The price reached a waiting trade's entry, but the AI's second look found that the reason for
   * the trade was gone (ADR-0134).
   */
  REASON_GONE,
  /**
   * An adopted strategy signalled, but another trade was already running on the market, and each
   * market holds one trade at a time (ADR-0136).
   */
  MARKET_TAKEN,
  /**
   * A newly adopted strategy signalled while it was on trial: it only practises and places no
   * orders yet (ADR-0148).
   */
  ON_TRIAL
}
