package ai.tradepilot.backtest;

/** Where a backtest's trade ideas come from (ADR-0027). Neither makes an AI call. */
public enum BacktestSource {

  /**
   * Every candle close in a trending market is a trade idea in the trend's direction, judged with
   * the minimum conviction; the code's own rules (reward-to-risk, size) still apply. Free and
   * available over the whole stored history.
   */
  CODE_RULES,

  /**
   * The AI's own past signals, re-planned with the strategy's levels. Shows how the AI's picks
   * would have traded, but only covers the time since signals were recorded.
   */
  RECORDED_AI
}
