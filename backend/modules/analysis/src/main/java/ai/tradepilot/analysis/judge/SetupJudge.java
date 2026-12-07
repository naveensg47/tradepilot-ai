package ai.tradepilot.analysis.judge;

/**
 * Port for the component that judges a setup (Strategy pattern): Claude today, a rule-based
 * baseline or a recorded-answer replayer for backtests later (Phase 3).
 */
public interface SetupJudge {

  /**
   * Judges whether the market offers a setup at this candle close.
   *
   * @param request the facts for one instrument and candle
   * @return a validated verdict, or why there is none; never throws for AI failures
   */
  JudgeResult judge(SetupRequest request);
}
