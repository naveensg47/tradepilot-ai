package ai.tradepilot.notification.feed;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.notification.Alert;
import ai.tradepilot.notification.AlertType;
import ai.tradepilot.notification.TestSettings;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

/** Unit tests for {@link AlertComposer}: which rows become alerts and how they read. */
class AlertComposerTest {

  private static final Instant AT = Instant.parse("2026-12-14T09:00:00Z");

  private final AlertComposer composer = new AlertComposer(TestSettings.settings());

  @Test
  void tradeOpenedShowsEntryStopTargetSizeAndRisk() {
    Alert alert =
        composer
            .tradeStep(step("FILLED", "Entry filled: 3 contracts at 2345.6", null, null, null))
            .orElseThrow();

    assertThat(alert.type()).isEqualTo(AlertType.TRADE_OPENED);
    assertThat(alert.text())
        .startsWith("🟢 Trade opened: Gold Sell at 2345.6")
        .contains("Stop 2352", "Final target 2330", "Size 3 contracts", "Risk $12.50");
  }

  @Test
  void tradeOpenedListsTargetsOneToThreeAndTheAisReasonOnOneLine() {
    TradeStep base = step("FILLED", "Entry filled", null, null, null);
    TradeStep withPlan =
        new TradeStep(
            base.eventId(),
            base.type(),
            base.detail(),
            base.at(),
            base.tradeId(),
            base.symbol(),
            base.direction(),
            base.entryPrice(),
            base.stopPrice(),
            base.takeProfitPrice(),
            base.filledContracts(),
            base.riskAmount(),
            null,
            null,
            null,
            new TradeStep.TradePlan(
                new BigDecimal("2340"),
                new BigDecimal("2335"),
                new BigDecimal("2330"),
                "Sellers rejected 2350 twice;\n the dollar is firm. " + "x".repeat(300),
                AT,
                null,
                "Failed stop hunt (AI market read)"));

    String text = composer.tradeStep(withPlan).orElseThrow().text();

    assertThat(text)
        .contains("Targets 2340 / 2335 / 2330")
        .contains(
            "\nStrategy: Failed stop hunt (AI market read)\nWhy: Sellers rejected 2350 twice; the dollar is firm.")
        .doesNotContain("Final target");
    String why = text.substring(text.indexOf("Why: ") + 5);
    assertThat(why).hasSizeLessThanOrEqualTo(AlertComposer.REASON_LENGTH).endsWith("…");
  }

  @Test
  void onlyTargetHitNotesBecomeTargetAlerts() {
    Alert tp1 =
        composer
            .tradeStep(step("PARTIAL_EXIT", "Target 1 (2340) reached at 2339.9.", null, null, null))
            .orElseThrow();
    assertThat(tp1.type()).isEqualTo(AlertType.TARGET_HIT);
    assertThat(tp1.text())
        .startsWith("🎯 Target 1 reached: Gold Sell at 2339.9")
        .contains("banked");

    assertThat(
            composer.tradeStep(
                step("PARTIAL_EXIT", "Target 2 (2335) reached at 2334.8.", null, null, null)))
        .get()
        .extracting(Alert::text)
        .asString()
        .contains("Target 2", "tighter stop");
    assertThat(
            composer.tradeStep(
                step(
                    "PARTIAL_EXIT",
                    "Target 1: took 1 of 3 contracts off at 2339.9; 2 stay open.",
                    null,
                    null,
                    null)))
        .isEmpty();
  }

  @Test
  void closedShowsResultAfterFeesAndPointsForAShort() {
    Alert win =
        composer
            .tradeStep(step("CLOSED", "Closed", "2330", new BigDecimal("24.1"), "TAKE_PROFIT"))
            .orElseThrow();
    assertThat(win.type()).isEqualTo(AlertType.TRADE_CLOSED);
    assertThat(win.text())
        .startsWith("✅ Trade closed: Gold Sell, final target reached")
        .contains("Result +$24.10 after fees (+15.6 points)", "Exit 2330 · Entry 2345.6");

    Alert loss =
        composer
            .tradeStep(step("CLOSED", "Closed", "2352", new BigDecimal("-12.8"), "STOP_LOSS"))
            .orElseThrow();
    assertThat(loss.text())
        .startsWith("🔴 Trade closed: Gold Sell, stop-loss hit")
        .contains("-$12.80", "(-6.4 points)");
  }

  @Test
  void disciplineAlertsCoverKillLockoutCooldownAndBackToTrading() {
    assertThat(composer.discipline(discipline("KILL", "KILL_SWITCH", null)))
        .get()
        .extracting(Alert::text)
        .asString()
        .startsWith("🛑 Kill switch pressed");
    assertThat(composer.discipline(discipline("STATE_CHANGED", "LOCKED_FOR_DAY", "ACTIVE")))
        .get()
        .extracting(Alert::text)
        .asString()
        .contains("No more trades today", "Daily loss limit reached");
    assertThat(composer.discipline(discipline("STATE_CHANGED", "COOLDOWN", "ACTIVE"))).isPresent();
    assertThat(composer.discipline(discipline("STATE_CHANGED", "ACTIVE", "COOLDOWN")))
        .get()
        .extracting(Alert::text)
        .asString()
        .contains("can take new trades again");
  }

  @Test
  void routinePausesAreNotDisciplineAlerts() {
    assertThat(composer.discipline(discipline("STATE_CHANGED", "PAUSED", "ACTIVE"))).isEmpty();
    assertThat(composer.discipline(discipline("STATE_CHANGED", "BLACKOUT", "ACTIVE"))).isEmpty();
    assertThat(composer.discipline(discipline("STATE_CHANGED", "ACTIVE", "PAUSED"))).isEmpty();
    assertThat(composer.discipline(discipline("SETTING_TIGHTENED", "dailyLossPct", null)))
        .isEmpty();
  }

  @Test
  void readyTradesAndMorningReportReadPlainly() {
    ReadyTradeRow ready =
        new ReadyTradeRow(
            7,
            "BTCUSD",
            "LONG",
            new BigDecimal("97000.0"),
            new BigDecimal("96700"),
            new BigDecimal("97400"),
            new BigDecimal("98200"),
            Instant.parse("2026-12-14T09:00:00Z"),
            AT,
            "Break and retest",
            "Buyers held the old\n ceiling.",
            null);

    assertThat(composer.readyArmed(ready).text())
        .startsWith("⏳ Ready trade waiting: Buy Bitcoin if the price reaches 97000")
        .contains("Stop 96700 · Target 1 97400 · Final 98200", "Waits until 14:30 IST")
        .contains("\nStrategy: Break and retest\nWhy: Buyers held the old ceiling.\n");
    assertThat(composer.readyFired(ready).text())
        .startsWith("⚡ Ready trade fired: Buy Bitcoin")
        .endsWith("\nStrategy: Break and retest");
    assertThat(
            composer
                .morningReport(new ReviewRow(3, LocalDate.of(2026, 12, 13), "  Two wins. "))
                .text())
        .isEqualTo("☀️ Morning report for Sun 13 Dec\n\nTwo wins.");
  }

  @Test
  void aWaitingTradeThatWasNotTakenSaysWhy() {
    ReadyTradeRow left =
        new ReadyTradeRow(
            7,
            "XAUTUSD",
            "LONG",
            new BigDecimal("3600.0"),
            new BigDecimal("3594"),
            new BigDecimal("3608"),
            new BigDecimal("3620"),
            Instant.parse("2026-12-14T09:00:00Z"),
            AT,
            "Break and retest",
            "Buyers held 3598.",
            "Price closed below 3598,\n the level this buy leaned on.");

    assertThat(composer.readyFired(left).text())
        .isEqualTo(
            "✋ Waiting trade not taken: Buy Gold at 3600\n"
                + "Why: Price closed below 3598, the level this buy leaned on.");
  }

  @Test
  void recoveryModeOnAndOffAreSafetyAlerts() {
    var on = composer.discipline(discipline("RECOVERY_MODE_ON", "RECOVERY_MODE", null));
    var off = composer.discipline(discipline("RECOVERY_MODE_OFF", "RECOVERY_MODE", null));

    assertThat(on)
        .hasValueSatisfying(a -> {
          assertThat(a.type()).isEqualTo(AlertType.DISCIPLINE);
          assertThat(a.text()).startsWith("🧯 Recovery mode on.").contains("only smaller");
        });
    assertThat(off)
        .hasValueSatisfying(a -> assertThat(a.text()).startsWith("✅ Recovery mode off."));
  }

  /** ADR-0155: the trader hears that a stop was missing and is back. */
  @Test
  void aPutBackStopIsReported() {
    Alert alert =
        composer
            .tradeStep(step("STOP_RESTORED", "The app put it back at 2352.", null, null, null))
            .orElseThrow();

    assertThat(alert.type()).isEqualTo(AlertType.OUTAGE);
    assertThat(alert.text())
        .startsWith("🛡 Stop-loss put back: Gold")
        .endsWith("The app put it back at 2352.");
  }

  private static TradeStep step(
      String type, String detail, String exit, BigDecimal pnl, String reason) {
    return new TradeStep(
        1,
        type,
        detail,
        AT,
        5,
        "XAUTUSD",
        "SHORT",
        new BigDecimal("2345.60"),
        new BigDecimal("2352.0"),
        new BigDecimal("2330"),
        3,
        new BigDecimal("12.5"),
        exit == null ? null : new BigDecimal(exit),
        pnl,
        reason);
  }

  private static DisciplineStep discipline(String type, String reason, String previous) {
    return new DisciplineStep(1, type, reason, "Daily loss limit reached.", previous, AT);
  }

  @Test
  void aTradeReviewSaysWhatWentRightAndWrongAndTheLesson() {
    Alert alert =
        composer.tradeReview(
            new TradeReviewRow(
                1,
                "XAUTUSD",
                "SHORT",
                new BigDecimal("-2.104"),
                "It ran 5 points your way.",
                "The stop sat inside normal swings.",
                "Put the stop above the last high."));

    assertThat(alert.type()).isEqualTo(AlertType.TRADE_CLOSED);
    assertThat(alert.text())
        .isEqualTo(
            "📝 What I learned: Gold Sell, -$2.10\n"
                + "Right: It ran 5 points your way.\n"
                + "Wrong: The stop sat inside normal swings.\n"
                + "Next time: Put the stop above the last high.");
  }
}
