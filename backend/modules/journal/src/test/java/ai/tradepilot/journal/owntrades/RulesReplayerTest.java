package ai.tradepilot.journal.owntrades;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ai.tradepilot.journal.owntrades.RulesReplay.Rule;
import ai.tradepilot.risk.discipline.DisciplineSetting;
import ai.tradepilot.risk.discipline.DisciplineSettings;
import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/**
 * Sizes and left-out trades under the app's limits. Every trade here is 1 BTC at 50,000 with 2
 * dollars of fees, so its real result is the price move less 2.
 */
class RulesReplayerTest {

  /** Loose limits; each test tightens the one it is about. */
  private static final DisciplineSettings LOOSE =
      DisciplineSettings.defaults()
          .with(DisciplineSetting.RISK_PCT, new BigDecimal("50"))
          .with(DisciplineSetting.MAX_LEVERAGE, new BigDecimal("50"))
          .with(DisciplineSetting.MAX_TRADES_PER_DAY, new BigDecimal("50"))
          .with(DisciplineSetting.DAILY_LOSS_PCT, new BigDecimal("50"))
          .with(DisciplineSetting.LOSS_STREAK, new BigDecimal("50"))
          .with(DisciplineSetting.GOOD_DAY_PCT, BigDecimal.ZERO)
          .with(DisciplineSetting.DRAWDOWN_BRAKE_PCT, BigDecimal.ZERO);

  @Test
  void riskAndTheTradesOwnStopSetTheSize() {
    // The stop is 498 away; with 2 of fees a full loss is 500, or 1% of the position.
    HistoryFiles files =
        account("10000")
            .order("2026-01-05 09:59:00", "buy", "", "entry")
            .trade("2026-01-05 10:00:00", "2026-01-05 10:05:00", 1000, 50000, 49502)
            .order("2026-01-05 10:05:00", "sell", "49502", "stop");

    RulesReplay replay = replay(files, with(DisciplineSetting.RISK_PCT, "2"));

    assertThat(replay.actual().net()).isEqualByComparingTo("-500");
    // 2% of 10,000 may be lost, so the position is 0.4 of the real one.
    assertThat(replay.withRules().net()).isEqualByComparingTo("-200");
    assertThat(replay.withRules().fees()).isEqualByComparingTo("0.80");
    assertThat(replay.withRules().worstTrade()).isEqualByComparingTo("-200");
    assertThat(replay.ownStop()).isEqualTo(1);
    assertThat(replay.moneyIn()).isEqualByComparingTo("10000");
  }

  @Test
  void withoutAnyStopTheLargestPositionSetsTheSize() {
    HistoryFiles files =
        account("1000").trade("2026-01-05 10:00:00", "2026-01-05 10:05:00", 1000, 50000, 49902);

    RulesReplay replay = replay(files, with(DisciplineSetting.MAX_LEVERAGE, "5"));

    // 5,000 instead of 50,000: a tenth of the real loss of 100.
    assertThat(replay.withRules().net()).isEqualByComparingTo("-10");
    assertThat(replay.ownStop()).isZero();
  }

  @Test
  void eachRuleLeavesOutTheTradesItWouldStop() {
    HistoryFiles files = account("50000");
    for (int hour = 10; hour < 16; hour++) {
      files.trade(
          "2026-01-05 " + hour + ":00:00", "2026-01-05 " + hour + ":30:00", 1000, 50000, 49500);
    }

    // Each trade is as big as the balance and loses 1% of it.
    assertThat(tradesLeft(files, DisciplineSetting.MAX_TRADES_PER_DAY, "4")).isEqualTo(4);
    // Just under 2% is gone after two trades, so the third is the one that reaches the limit.
    assertThat(tradesLeft(files, DisciplineSetting.DAILY_LOSS_PCT, "2")).isEqualTo(3);
    // After two losses in a row a break of 60 minutes: 11:30 to 12:30 stops the 12:00 trade, and
    // each later loss starts a new break.
    assertThat(tradesLeft(files, DisciplineSetting.LOSS_STREAK, "2")).isEqualTo(4);
  }

  @Test
  void countsOpenTradesAndPassesMoneyMovesOn() {
    HistoryFiles files =
        account("1000")
            .fill("2026-01-05 10:00:00", "buy", 1000, "50000")
            .fill("2026-01-05 10:01:00", "XAUTUSD", "normal", "buy", 1000, "4000", "gold-in")
            .fill("2026-01-05 10:05:00", "sell", 1000, "49902")
            .fill("2026-01-05 10:06:00", "XAUTUSD", "normal", "sell", 1000, "4000", "gold-out")
            .asset("2026-01-05 11:00:00", "deposit", "", "4100", "5000")
            .trade("2026-01-05 12:00:00", "2026-01-05 12:05:00", 1000, 50000, 50102);

    RulesReplay replay =
        replay(
            files,
            with(DisciplineSetting.MAX_LEVERAGE, "1")
                .with(DisciplineSetting.MAX_OPEN_POSITIONS, BigDecimal.ONE));

    // Gold is left out. First 1,000 in BTC loses 2; then 5,098 in BTC wins 0.2%.
    assertThat(replay.withRules().trades()).isEqualTo(2);
    assertThat(replay.withRules().net()).isEqualByComparingTo("8.20");
    assertThat(replay.moneyIn()).isEqualByComparingTo("5100");
    assertThat(replay.steps()).extracting(RulesReplay.Step::rule).containsExactly(Rule.values());
    assertThat(replay.steps().getFirst().trades()).isEqualTo(3);
  }

  @Test
  void recoveryModeHalvesTheRisk() {
    HistoryFiles files =
        account("10000")
            .order("2026-01-05 09:59:00", "buy", "", "entry")
            .trade("2026-01-05 10:00:00", "2026-01-05 10:05:00", 1000, 50000, 49502)
            .order("2026-01-05 10:05:00", "sell", "49502", "stop-1")
            .trade("2026-01-06 10:00:00", "2026-01-06 10:05:00", 1000, 50000, 49502)
            .order("2026-01-06 10:05:00", "sell", "49502", "stop-2");

    RulesReplay replay =
        replay(
            files,
            with(DisciplineSetting.RISK_PCT, "10")
                .with(DisciplineSetting.DRAWDOWN_BRAKE_PCT, new BigDecimal("5")));

    // 10% of 10,000, then 5% instead of 10% of 9,000.
    assertThat(replay.steps().getLast().net()).isEqualByComparingTo("-1450");
    assertThat(replay.steps().get(4).net()).isEqualByComparingTo("-1900");
  }

  @Test
  void needsTheBalanceAtTheFirstTrade() {
    HistoryFiles files =
        new HistoryFiles().trade("2026-01-05 10:00:00", "2026-01-05 10:05:00", 1000, 50000, 50010);

    assertThatThrownBy(() -> replay(files, LOOSE)).hasMessageContaining("Add Asset History");
  }

  /** An account with this balance before the first trade. */
  private static HistoryFiles account(String balance) {
    return new HistoryFiles().asset("2026-01-05 09:00:00", "deposit", "", balance, balance);
  }

  private static DisciplineSettings with(DisciplineSetting setting, String value) {
    return LOOSE.with(setting, new BigDecimal(value));
  }

  private static int tradesLeft(HistoryFiles files, DisciplineSetting setting, String value) {
    DisciplineSettings settings =
        with(DisciplineSetting.MAX_LEVERAGE, "1").with(setting, new BigDecimal(value));
    return replay(files, settings).withRules().trades();
  }

  private static RulesReplay replay(HistoryFiles files, DisciplineSettings settings) {
    return RulesReplayer.replay(
        new AccountHistory(
            DeltaHistoryParser.fills(files.fills()),
            DeltaHistoryParser.orders(files.orders()),
            DeltaHistoryParser.entries(files.assets())),
        settings);
  }
}
