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
}
