package ai.tradepilot.notification;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

/** Alerts in sleep mode (ADR-0052): only unusual ones go out; the rest come as one summary. */
class SleepAlertsTest {

  private final FakeChannel channel = new FakeChannel();
  private boolean asleep = true;
  private final QuietHours quiet = new QuietHours(() -> asleep);
  private final Clock clock = Clock.fixed(Instant.parse("2026-12-15T01:30:00Z"), ZoneOffset.UTC);
  private final AlertService service =
      new AlertService(
          channel, new InMemoryAlertPreferences(), TestSettings.settings(), quiet, clock);
  private final WakeUpSummary summary =
      new WakeUpSummary(quiet, service, TestSettings.settings(), clock);

  @Test
  void routineAlertsWaitAndUnusualOnesWakeTheTraderWithAPanicHint() {
    assertThat(service.deliver(new Alert(AlertType.TRADE_OPENED, "Trade opened")))
        .isEqualTo(AlertService.Outcome.HELD_FOR_MORNING);
    assertThat(service.deliver(new Alert(AlertType.DISCIPLINE, "🛑 Kill switch")))
        .isEqualTo(AlertService.Outcome.SENT);

    assertThat(channel.sent).hasSize(1);
    assertThat(channel.sent.getFirst()).startsWith("🛑 Kill switch").contains("/panic");
  }

  @Test
  void onWakingOneSummaryThenTheMorningReport() {
    summary.check();
    service.deliver(new Alert(AlertType.TRADE_OPENED, "opened"));
    service.deliver(new Alert(AlertType.TRADE_OPENED, "opened"));
    service.deliver(new Alert(AlertType.TRADE_CLOSED, "closed"));
    service.deliver(new Alert(AlertType.MORNING_REPORT, "📋 Morning report"));
    assertThat(channel.sent).isEmpty();

    asleep = false;
    summary.check();
    summary.check();

    assertThat(channel.sent)
        .containsExactly(
            "☀️ Sleep mode ended at 07:00 IST. While you slept: 2 trades opened, 1 trade closed."
                + "\nDetails are on the Trades page.",
            "📋 Morning report");
  }

  @Test
  void noSummaryWhenNothingWasHeld() {
    summary.check();
    asleep = false;
    summary.check();

    assertThat(channel.sent).isEmpty();
  }

  @Test
  void awakeEverythingGoesOutAsBefore() {
    asleep = false;

    service.deliver(new Alert(AlertType.TRADE_OPENED, "Trade opened"));

    assertThat(channel.sent).containsExactly("Trade opened");
  }
}
