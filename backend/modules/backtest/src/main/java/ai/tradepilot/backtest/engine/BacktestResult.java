package ai.tradepilot.backtest.engine;

import java.util.List;
import java.util.Map;

/**
 * What a replay produced.
 *
 * @param metrics headline numbers
 * @param trades every simulated trade, oldest first
 * @param equityCurve balance after each trade, starting with the opening balance
 * @param ideas trade ideas seen (setups the rules were asked about)
 * @param skipped ideas not taken, by reason (a signal rule such as {@code LOW_REWARD_TO_RISK}, or a
 *     discipline limit such as {@code DAILY_LOSS_LIMIT})
 * @param notFilled entries whose limit price was not reached within one candle
 */
public record BacktestResult(
    BacktestMetrics metrics,
    List<BacktestTrade> trades,
    List<EquityPoint> equityCurve,
    int ideas,
    Map<String, Integer> skipped,
    int notFilled) {

  /** Copies the collections. */
  public BacktestResult {
    trades = List.copyOf(trades);
    equityCurve = List.copyOf(equityCurve);
    skipped = Map.copyOf(skipped);
  }
}
