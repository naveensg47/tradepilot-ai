package ai.tradepilot.api.insights;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.risk.sizing.PositionSize;
import ai.tradepilot.signal.decision.SignalStatus;
import ai.tradepilot.signal.decision.SignalTracking;
import ai.tradepilot.signal.decision.TradeSignal;
import ai.tradepilot.signal.levels.TradeLevels;
import java.math.BigDecimal;
import java.time.Instant;
import org.junit.jupiter.api.Test;

/** Unit tests for the plain-money result on {@link DecisionSummaryView}. */
class DecisionSummaryViewTest {

  @Test
  void openTradeHasNoMoneyResult() {
    assertThat(DecisionSummaryView.resultUsd(signal(SignalTracking.created()))).isNull();
  }

  @Test
  void closedTradeResultIsRMultipleTimesMoneyAtRisk() {
    assertThat(DecisionSummaryView.resultUsd(signal(closed("2.00")))).isEqualByComparingTo("99.60");
    assertThat(DecisionSummaryView.resultUsd(signal(closed("-1.00"))))
        .isEqualByComparingTo("-49.80");
  }

  /** A closed tracking state with the given result in R. */
  private static SignalTracking closed(String resultR) {
    Instant at = Instant.parse("2026-12-07T12:00:00Z");
    return new SignalTracking(
        SignalStatus.STOPPED,
        0,
        at,
        at.plusSeconds(3600),
        new BigDecimal("95400"),
        new BigDecimal(resultR),
        BigDecimal.ZERO,
        new BigDecimal("-1"));
  }

  /** A long signal risking 49.80 USD. */
  private static TradeSignal signal(SignalTracking tracking) {
    return new TradeSignal(
        Direction.LONG,
        SetupType.TREND_PULLBACK,
        4,
        new TradeLevels(
            new BigDecimal("96000"),
            new BigDecimal("95400"),
            new BigDecimal("96600"),
            new BigDecimal("97200"),
            new BigDecimal("97800"),
            new BigDecimal("600"),
            new BigDecimal("3.0"),
            null),
        new PositionSize(
            83, new BigDecimal("49.80"), new BigDecimal("7968.00"), new BigDecimal("0.80"), false),
        new BigDecimal("10000"),
        tracking,
        null);
  }
}
