package ai.tradepilot.backtest.mapreplay;

/** How long each idea is watched in the replay (ADR-0063). */
public enum ReplayWindow {
  /**
   * Until it ended live: replaced, expired, stopped first or fired. Closest to what the autopilot
   * actually did, but judged on real-market candles and costs instead of testnet fills.
   */
  AS_LIVED,
  /**
   * Until its own expiry, as if no newer read had replaced it. The gap to {@link #AS_LIVED} shows
   * what replacing ideas cost or saved.
   */
  TO_EXPIRY
}
