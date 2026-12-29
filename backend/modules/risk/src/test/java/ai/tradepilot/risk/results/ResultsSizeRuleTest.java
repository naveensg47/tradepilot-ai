package ai.tradepilot.risk.results;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.risk.results.ResultsSize.Basis;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Tests when recent results shrink a market and trade type, and when its size comes back. */
class ResultsSizeRuleTest {

  private static final ResultsSizeSettings S = ResultsSizeSettings.defaults();

  @Test
  void aFewLossesAreNotEnoughToJudge() {
    ResultsSize size = judge(TradingStyle.SCALP, results(TradingStyle.SCALP, "-1", 7));

    assertThat(size.cut()).isFalse();
    assertThat(size.basis()).isEqualTo(Basis.TOO_FEW);
    assertThat(judge(TradingStyle.SCALP, List.of()).averageR()).isNull();
  }

  @Test
  void aLosingTypeIsHalvedAndItsOwnResultsDecide() {
    List<TradeResult> trades = new ArrayList<>(results(TradingStyle.INTRADAY, "0.5", 8));
    trades.addAll(results(TradingStyle.SCALP, "-0.5", 8));

    ResultsSize scalp = judge(TradingStyle.SCALP, trades);
    assertThat(scalp.share()).isEqualByComparingTo("0.5");
    assertThat(scalp.basis()).isEqualTo(Basis.TYPE);
    assertThat(scalp.why()).contains("last 8 trades").contains("0 won");
    assertThat(judge(TradingStyle.INTRADAY, trades).cut()).isFalse();
  }

  @Test
  void aTypeWithTooFewTradesIsJudgedByItsMarket() {
    List<TradeResult> trades = new ArrayList<>(results(null, "-0.4", 9));
    trades.addAll(results(TradingStyle.SWING, "0.3", 1));

    ResultsSize swing = judge(TradingStyle.SWING, trades);

    assertThat(swing.basis()).isEqualTo(Basis.MARKET);
    assertThat(swing.cut()).isTrue();
    assertThat(swing.trades()).isEqualTo(10);
    assertThat(swing.winners()).isEqualTo(1);
  }

  /** Between the two levels the size stays as it was, so one trade does not switch it. */
  @Test
  void theSizeComesBackOnlyOnceTheAverageIsClearlyPositive() {
    List<TradeResult> trades = new ArrayList<>(results(TradingStyle.SCALP, "-0.5", 10));
    trades.addAll(results(TradingStyle.SCALP, "0.6", 5)); // average 0.05: still half
    assertThat(judge(TradingStyle.SCALP, trades).cut()).isTrue();
    assertThat(judge(TradingStyle.SCALP, trades).why()).contains("not made up for earlier losses");
    trades.addAll(results(TradingStyle.SCALP, "0.6", 1)); // average 0.16: full size again
    assertThat(judge(TradingStyle.SCALP, trades).cut()).isFalse();
    trades.addAll(
        results(TradingStyle.SCALP, "-0.5", 2)); // average 0.16 still, as two old losses leave
    assertThat(judge(TradingStyle.SCALP, trades).cut()).isFalse();
  }

  @Test
  void aWinningTypeNeverGetsMoreThanItsUsualSize() {
    assertThat(judge(TradingStyle.SWING, results(TradingStyle.SWING, "3", 20)).share())
        .isEqualByComparingTo("1");
  }

  @Test
  void switchedOffChangesNothing() {
    var off =
        new ResultsSizeSettings(false, 10, 8, S.cutBelowR(), S.restoreAtR(), S.share(), S.floor());
    List<TradeResult> trades = results(TradingStyle.SCALP, "-1", 20);

    assertThat(ResultsSizeRule.judge(TradingStyle.SCALP, trades, off)).isSameAs(ResultsSize.USUAL);
  }

  @Test
  void aTypingMistakeInTheSettingsNeverRaisesTheSize() {
    var odd =
        new ResultsSizeSettings(
            true, 0, 99, BigDecimal.ONE, BigDecimal.ZERO, BigDecimal.TEN, BigDecimal.ZERO);

    assertThat(odd.window()).isEqualTo(1);
    assertThat(odd.minTrades()).isEqualTo(1);
    assertThat(odd.restoreAtR()).isEqualByComparingTo("1");
    assertThat(odd.share()).isEqualByComparingTo("0.5");
    assertThat(odd.floor()).isEqualByComparingTo("0.25");
  }

  /** Judges trades listed oldest first. */
  private static ResultsSize judge(TradingStyle style, List<TradeResult> oldestFirst) {
    return ResultsSizeRule.judge(style, oldestFirst.reversed(), S);
  }

  /** The same result a number of times. */
  private static List<TradeResult> results(TradingStyle style, String r, int count) {
    return Collections.nCopies(count, new TradeResult(style, new BigDecimal(r)));
  }
}
