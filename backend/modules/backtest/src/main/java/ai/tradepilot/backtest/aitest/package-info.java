/**
 * Tests the AI's market read on past moments (ADR-0137): does it predict better than chance, and
 * which version of its instructions predicts best?
 *
 * <p>{@link ai.tradepilot.backtest.aitest.MomentPicker} draws random past moments after the model's
 * training ended. {@link ai.tradepilot.backtest.aitest.PastMarket} rebuilds each read with the live
 * code on candles that had closed by then. {@link ai.tradepilot.backtest.aitest.ReadScorer}
 * compares the answers with what followed, after costs, and with random entries of the same size.
 * {@link ai.tradepilot.backtest.aitest.Scoreboard} says what the sample can and cannot prove.
 * {@link ai.tradepilot.backtest.aitest.AiTestService} runs a test step by step within the daily AI
 * cap.
 *
 * <p>Nothing here places an order or changes the live instructions.
 */
package ai.tradepilot.backtest.aitest;
