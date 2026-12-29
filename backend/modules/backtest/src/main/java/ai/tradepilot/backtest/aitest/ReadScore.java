package ai.tradepilot.backtest.aitest;

import java.util.List;

/**
 * What became of one past answer (ADR-0137).
 *
 * @param chanceHigherPct the AI's chance that the price would be higher after the forecast hours
 * @param movePct how far the price really moved by then, in percent
 * @param trades the trades that were entered
 * @param refused plans the live rules would not have traded
 * @param notReached waiting trades whose price never came
 */
public record ReadScore(
    int chanceHigherPct, double movePct, List<TradeScore> trades, int refused, int notReached) {

  /** Never null. */
  public ReadScore {
    trades = trades == null ? List.of() : List.copyOf(trades);
  }

  /** Whether the AI leaned to one side and the price moved, so the forecast is right or wrong. */
  boolean hasForecast() {
    return chanceHigherPct != 50 && movePct != 0;
  }

  /** Whether the AI leaned towards a rise. */
  boolean saidHigher() {
    return chanceHigherPct > 50;
  }

  /** Whether the price rose. */
  boolean wentHigher() {
    return movePct > 0;
  }

  /** Average result after costs of this read's trades, in multiples of the risk. */
  double averageR() {
    return trades.stream().mapToDouble(TradeScore::netR).average().orElse(0);
  }

  /** How much better this read's trades did than random entries, per trade. */
  double edgeR() {
    return trades.stream().mapToDouble(t -> t.netR() - t.chanceNetR()).average().orElse(0);
  }
}
