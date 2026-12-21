package ai.tradepilot.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** Unit tests for {@link AlertService}: switches, defaults and the test message. */
class AlertServiceTest {

  private final FakeChannel channel = new FakeChannel();
  private final InMemoryAlertPreferences preferences = new InMemoryAlertPreferences();
  private final AlertService service =
      new AlertService(
          channel,
          preferences,
          TestSettings.settings(),
          new QuietHours(() -> false),
          Clock.fixed(Instant.parse("2026-12-14T00:00:00Z"), ZoneOffset.UTC));

  @Test
  void usesEachTypesDefaultUntilChanged() {
    assertThat(service.switches())
        .containsEntry(AlertType.TRADE_OPENED, true)
        .containsEntry(AlertType.READY_ARMED, false)
        .hasSize(AlertType.values().length);

    Map<AlertType, Boolean> after =
        service.update(Map.of(AlertType.READY_ARMED, true, AlertType.TRADE_OPENED, false));

    assertThat(after)
        .containsEntry(AlertType.READY_ARMED, true)
        .containsEntry(AlertType.TRADE_OPENED, false);
  }

  @Test
  void sendsOnlySwitchedOnAlerts() {
    service.update(Map.of(AlertType.TRADE_OPENED, false));

    assertThat(service.deliver(new Alert(AlertType.TRADE_OPENED, "a")))
        .isEqualTo(AlertService.Outcome.SWITCHED_OFF);
    assertThat(service.deliver(new Alert(AlertType.TRADE_CLOSED, "b")))
        .isEqualTo(AlertService.Outcome.SENT);
    assertThat(channel.sent).containsExactly("b");
  }

  @Test
  void skipsQuietlyWhenTelegramIsNotSetUp() {
    channel.configured = false;

    assertThat(service.deliver(new Alert(AlertType.TRADE_CLOSED, "b")))
        .isEqualTo(AlertService.Outcome.NOT_CONFIGURED);
    assertThatThrownBy(service::sendTest)
        .isInstanceOf(AlertDeliveryException.class)
        .hasMessageContaining("TELEGRAM_BOT_TOKEN");
  }

  @Test
  void testMessageIgnoresTheSwitches() {
    for (AlertType type : AlertType.values()) {
      service.update(Map.of(type, false));
    }

    service.sendTest();

    assertThat(channel.sent).singleElement().asString().contains("test message");
  }

  @Test
  void cutsTextLongerThanTelegramAllows() {
    Alert alert = new Alert(AlertType.MORNING_REPORT, "x".repeat(5000));

    assertThat(alert.text()).hasSizeLessThanOrEqualTo(Alert.MAX_LENGTH).endsWith("in the app)");
  }

  @Test
  void anAlertWithAChartGoesOutAsAPhoto() {
    Alert alert = new Alert(AlertType.TRADE_OPENED, "opened").withChart(new byte[] {1});

    assertThat(service.deliver(alert)).isEqualTo(AlertService.Outcome.SENT);
    assertThat(channel.photos).containsExactly("opened");
    assertThat(channel.sent).isEmpty();
  }

  @Test
  void aRefusedChartStillSendsTheText() {
    channel.photoFailures.add(new AlertDeliveryException("photo refused", false));

    service.deliver(new Alert(AlertType.TRADE_CLOSED, "closed").withChart(new byte[] {1}));

    assertThat(channel.sent).containsExactly("closed");
  }

  @Test
  void aNetworkProblemWithTheChartIsRetriedLater() {
    channel.photoFailures.add(new AlertDeliveryException("timeout", true));
    Alert alert = new Alert(AlertType.TRADE_CLOSED, "closed").withChart(new byte[] {1});

    assertThatThrownBy(() -> service.deliver(alert)).isInstanceOf(AlertDeliveryException.class);
    assertThat(channel.sent).isEmpty();
  }

  /** U15: delivery health counts sends, failures by kind, and charts replaced by text. */
  @Test
  void deliveryHealthCountsWhatHappened() {
    assertThat(service.delivery().lastSentAt()).isNull();

    channel.photoFailures.add(new AlertDeliveryException("photo refused", false));
    service.deliver(new Alert(AlertType.TRADE_CLOSED, "closed").withChart(new byte[] {1}));
    channel.photoFailures.add(new AlertDeliveryException("timeout", true));
    Alert retried = new Alert(AlertType.TRADE_CLOSED, "again").withChart(new byte[] {1});
    assertThatThrownBy(() -> service.deliver(retried)).isInstanceOf(AlertDeliveryException.class);

    DeliveryHealth.Snapshot health = service.delivery();
    assertThat(health.sent()).isEqualTo(1);
    assertThat(health.chartFallbacks()).isEqualTo(1);
    assertThat(health.failed()).isEqualTo(1);
    assertThat(health.lastFailure()).isEqualTo(DeliveryHealth.Failure.UNREACHABLE);
    assertThat(health.lastSentAt()).isEqualTo(Instant.parse("2026-12-14T00:00:00Z"));
  }

  /** IR-06: a text over the caption limit goes as a short caption plus the full text once. */
  @Test
  void aLongTextGoesAsShortCaptionThenTheFullText() {
    channel.captionLimit = 20;
    String text = "Trade closed: +12.50\n" + "details ".repeat(10);

    service.deliver(new Alert(AlertType.TRADE_CLOSED, text).withChart(new byte[] {1}));

    assertThat(channel.photos).containsExactly("Trade closed: +12.50");
    assertThat(channel.sent).containsExactly(text);
  }

  /**
   * IR-07 / Sprint 00 B00-F05: the chart was delivered, the follow-up text failed with a network
   * problem; the retry sends only the text, never the chart again.
   */
  @Test
  void aRetryAfterTheTextFailedNeverResendsTheChart() {
    channel.captionLimit = 20;
    channel.failures.add(new AlertDeliveryException("Telegram answered HTTP 502", true));
    String text = "Trade opened\n" + "x".repeat(100);
    Alert alert = new Alert(AlertType.TRADE_OPENED, text).withChart(new byte[] {1});
    DeliveryReceipt receipt = new DeliveryReceipt();

    assertThatThrownBy(() -> service.deliver(alert, receipt))
        .isInstanceOf(AlertDeliveryException.class);
    assertThat(receipt.has(DeliveryReceipt.Part.PHOTO)).isTrue();
    assertThat(receipt.has(DeliveryReceipt.Part.TEXT)).isFalse();

    assertThat(service.deliver(alert, receipt)).isEqualTo(AlertService.Outcome.SENT);

    assertThat(channel.photos).as("chart sent once").hasSize(1);
    assertThat(channel.sent).containsExactly(text);
    assertThat(receipt.delivered())
        .containsExactlyInAnyOrder(DeliveryReceipt.Part.PHOTO, DeliveryReceipt.Part.TEXT);
  }

  /** A refused chart falls back to the text once, and a retry does not send the text again. */
  @Test
  void aRefusedChartFallsBackToTextOnlyOnce() {
    channel.photoFailures.add(new AlertDeliveryException("photo refused", false));
    Alert alert = new Alert(AlertType.TRADE_CLOSED, "closed").withChart(new byte[] {1});
    DeliveryReceipt receipt = new DeliveryReceipt();

    service.deliver(alert, receipt);
    service.deliver(alert, receipt);

    assertThat(channel.photos).isEmpty();
    assertThat(channel.sent).containsExactly("closed");
  }

  /** A plain text alert delivered once is not sent again with the same receipt. */
  @Test
  void aDeliveredTextIsNotRepeatedWithTheSameReceipt() {
    DeliveryReceipt receipt = new DeliveryReceipt();
    Alert alert = new Alert(AlertType.TRADE_CLOSED, "closed");

    service.deliver(alert, receipt);
    service.deliver(alert, receipt);

    assertThat(channel.sent).containsExactly("closed");
  }

  /** IR-06: the 4000-character cut never splits an emoji. */
  @Test
  void theMessageCutNeverSplitsAnEmoji() {
    String text = "a".repeat(Alert.MAX_LENGTH - 26) + "😀".repeat(100);

    String cut = new Alert(AlertType.MORNING_REPORT, text).text();

    assertThat(cut.length()).isLessThanOrEqualTo(Alert.MAX_LENGTH);
    assertThat(cut).endsWith("in the app)");
    String body = cut.substring(0, cut.indexOf("\n… (full text"));
    assertThat(Character.isHighSurrogate(body.charAt(body.length() - 1))).isFalse();
  }
}
