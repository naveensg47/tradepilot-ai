package ai.tradepilot.signal.scorecard;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;

/**
 * Totals for one instrument (or all of them).
 *
 * @param symbol instrument, or {@code ALL}
 * @param calls calls made
 * @param waitingOrLive calls not finished yet
 * @param missed calls whose entry never came
 * @param wins calls that ended in profit
 * @param losses calls that ended in a loss
 * @param winRatePct wins out of wins plus losses, in percent; {@code null} before any result
 * @param tp1Hits calls that reached TP1
 * @param tp2Hits calls that reached TP2
 * @param tp3Hits calls that reached TP3
 * @param pointsWon points of the winners
 * @param pointsLost points of the losers (negative)
 * @param netPoints the sum
 */
public record ScoreLine(
    String symbol,
    int calls,
    int waitingOrLive,
    int missed,
    int wins,
    int losses,
    BigDecimal winRatePct,
    int tp1Hits,
    int tp2Hits,
    int tp3Hits,
    BigDecimal pointsWon,
    BigDecimal pointsLost,
    BigDecimal netPoints) {

  /**
   * Adds up calls.
   *
   * @param symbol the label of the line
   * @param calls the calls
   * @return the totals
   */
  public static ScoreLine of(String symbol, List<Prediction> calls) {
    int open = 0;
    int missed = 0;
    int wins = 0;
    int losses = 0;
    int tp1 = 0;
    int tp2 = 0;
    int tp3 = 0;
    BigDecimal won = BigDecimal.ZERO;
    BigDecimal lost = BigDecimal.ZERO;
    for (Prediction p : calls) {
      switch (p.result()) {
        case WAITING, LIVE -> open++;
        case MISSED -> missed++;
        case WIN -> wins++;
        case LOSS -> losses++;
        case FLAT -> {
          // counted only as a call
        }
      }
      tp1 += p.bestTarget() >= 1 ? 1 : 0;
      tp2 += p.bestTarget() >= 2 ? 1 : 0;
      tp3 += p.bestTarget() >= 3 ? 1 : 0;
      if (p.points() != null && p.result().decided()) {
        if (p.points().signum() > 0) {
          won = won.add(p.points());
        } else {
          lost = lost.add(p.points());
        }
      }
    }
    BigDecimal rate =
        wins + losses == 0
            ? null
            : BigDecimal.valueOf(100L * wins)
                .divide(BigDecimal.valueOf(wins + losses), 1, RoundingMode.HALF_UP);
    return new ScoreLine(
        symbol,
        calls.size(),
        open,
        missed,
        wins,
        losses,
        rate,
        tp1,
        tp2,
        tp3,
        won,
        lost,
        won.add(lost));
  }
}
