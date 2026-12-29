package ai.tradepilot.notification.feed;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.execution.autopilot.TradingAccountService;
import ai.tradepilot.notification.AlertDeliveryException;
import ai.tradepilot.notification.AlertService;
import ai.tradepilot.notification.AlertType;
import ai.tradepilot.notification.FakeChannel;
import ai.tradepilot.notification.InMemoryAlertPreferences;
import ai.tradepilot.notification.QuietHours;
import ai.tradepilot.notification.TestSettings;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** Unit tests for {@link AlertPoller}: start at the present, cursors, retries, switches. */
class AlertPollerTest {

  private final InMemoryAlertFeed feed = new InMemoryAlertFeed();
  private final FakeChannel channel = new FakeChannel();
  private final AlertService service =
      new AlertService(
          channel,
          new InMemoryAlertPreferences(),
          TestSettings.settings(),
          new QuietHours(() -> false),
          Clock.fixed(Instant.parse("2026-12-14T00:00:00Z"), ZoneOffset.UTC));
  private final TrialAlertComposer trials =
      new TrialAlertComposer(
          TestSettings.settings(), mock(TradingAccountService.class), mock(ExchangeGateway.class));
  private final AlertPoller poller =
      new AlertPoller(
          feed,
          new AlertComposer(TestSettings.settings()),
          trials,
          service,
          TestSettings.settings());

  @BeforeEach
  void oldRowsExistBeforeTheFirstStart() {
    feed.reviews.add(new ReviewRow(1, LocalDate.of(2026, 12, 12), "old"));
  }

  @Test
  void firstStartBeginsAtThePresentAndNeverReplaysOldRows() {
    poller.poll();

    assertThat(channel.sent).isEmpty();
    assertThat(feed.cursors.get(FeedSource.REVIEWS).lastId()).isEqualTo(1);

    feed.reviews.add(new ReviewRow(2, LocalDate.of(2026, 12, 13), "new"));
    poller.poll();
    poller.poll();

    assertThat(channel.sent).singleElement().asString().contains("new");
    assertThat(feed.cursors.get(FeedSource.REVIEWS).lastId()).isEqualTo(2);
  }

  @Test
  void aReplacedStrategyIsAnnounced() {
    poller.poll();
    feed.strategyActions.add(
        new StrategyHealthRow(
            5,
            "XAUTUSD",
            "INTRADAY",
            "REPLACED",
            "EMA_CROSS {fast=9, slow=21} 15m, stop 8, target 12",
            "Stopped working: loses clearly.",
            "Replaced by TREND_DIP {level=35, trend=200} on 15m candles."));
    poller.poll();

    assertThat(channel.sent)
        .singleElement()
        .asString()
        .contains("Strategy replaced")
        .contains("intraday")
        .contains("Replaced by TREND_DIP");
  }

  @Test
  void aTemporaryFailureIsRetriedThenGivenUpSoTheRestFlows() {
    poller.poll();
    feed.reviews.add(new ReviewRow(2, LocalDate.of(2026, 12, 13), "first"));
    feed.reviews.add(new ReviewRow(3, LocalDate.of(2026, 12, 14), "second"));
    for (int i = 0; i < 3; i++) {
      channel.failures.add(new AlertDeliveryException("Telegram answered HTTP 502", true));
    }

    poller.poll();
    poller.poll();
    assertThat(channel.sent).isEmpty();
    assertThat(feed.cursors.get(FeedSource.REVIEWS).lastId()).as("held for a retry").isEqualTo(1);

    poller.poll();

    assertThat(channel.sent).singleElement().asString().contains("second");
    assertThat(feed.cursors.get(FeedSource.REVIEWS).lastId()).isEqualTo(3);
  }

  @Test
  void aPermanentFailureIsSkippedAtOnce() {
    poller.poll();
    feed.reviews.add(new ReviewRow(2, LocalDate.of(2026, 12, 13), "first"));
    channel.failures.add(new AlertDeliveryException("chat not found", false));

    poller.poll();

    assertThat(channel.sent).isEmpty();
    assertThat(feed.cursors.get(FeedSource.REVIEWS).lastId()).isEqualTo(2);
  }

  @Test
  void switchedOffAlertsMoveTheCursorWithoutSending() {
    poller.poll();
    service.update(Map.of(AlertType.MORNING_REPORT, false));
    feed.reviews.add(new ReviewRow(2, LocalDate.of(2026, 12, 13), "first"));

    poller.poll();

    assertThat(channel.sent).isEmpty();
    assertThat(feed.cursors.get(FeedSource.REVIEWS).lastId()).isEqualTo(2);
  }

  /** The trial of one gold strategy, ended or still running. */
  private static TrialRow trial(long id, Instant endedAt) {
    return new TrialRow(
        id, UUID.randomUUID(), "XAUTUSD", "SWING", "abc", "BREAKOUT", 0, 3, 0, -2.4, endedAt);
  }

  @Test
  void aTrialThatEndedIsToldOnceAlsoAfterARestart() {
    InMemoryReceiptStore store = new InMemoryReceiptStore();
    feed.trialsPassed.add(trial(1, Instant.EPOCH));
    pollerWith(store).poll();
    assertThat(channel.sent).as("ended before the first start").isEmpty();

    feed.trialsPassed.add(trial(2, Instant.EPOCH));
    pollerWith(store).poll();
    pollerWith(store).poll();

    assertThat(channel.sent).singleElement().asString().contains("Trial over");
  }

  @Test
  void aLongerTrialIsToldOnceEvenWhenFoundOutOfOrder() {
    feed.trialsExtended.add(trial(9, null));
    channel.failures.add(new AlertDeliveryException("Telegram answered HTTP 502", true));
    poller.poll();
    assertThat(channel.sent).isEmpty();
    poller.poll();
    assertThat(channel.sent).as("tried again").hasSize(1);

    feed.trialsExtended.add(trial(4, null));
    poller.poll();
    pollerWith(new InMemoryReceiptStore()).poll();

    assertThat(channel.sent).hasSize(2).allMatch(t -> t.contains("Trial goes on"));
  }

  @Test
  void trialMessagesFollowTheStrategyCheckSwitch() {
    poller.poll();
    service.update(Map.of(AlertType.STRATEGY_HEALTH, false));
    feed.trialsPassed.add(trial(2, Instant.EPOCH));
    feed.trialsExtended.add(trial(3, null));
    poller.poll();
    service.update(Map.of(AlertType.STRATEGY_HEALTH, true));
    poller.poll();

    assertThat(channel.sent).as("not sent later either").isEmpty();
  }

  /** A poller that keeps its receipts in this store, as a restarted app reads them back. */
  private AlertPoller pollerWith(ReceiptStore store) {
    return new AlertPoller(
        feed,
        new AlertComposer(TestSettings.settings()),
        trials,
        service,
        TestSettings.settings(),
        null,
        store);
  }

  @Test
  void triesSurviveARestartSoAnAlertIsNotRetriedForever() {
    InMemoryReceiptStore store = new InMemoryReceiptStore();
    pollerWith(store).poll();
    feed.reviews.add(new ReviewRow(2, LocalDate.of(2026, 12, 13), "first"));
    for (int i = 0; i < 5; i++) {
      channel.failures.add(new AlertDeliveryException("Telegram answered HTTP 502", true));
    }

    pollerWith(store).poll();
    pollerWith(store).poll();
    assertThat(store.load(FeedSource.REVIEWS, 2).attempts()).isEqualTo(2);
    // Restarted: a new poller, same store. The third try is the last one.
    pollerWith(store).poll();

    assertThat(feed.cursors.get(FeedSource.REVIEWS).lastId()).as("given up").isEqualTo(2);
    assertThat(store.size()).as("forgotten once passed").isZero();
  }

  @Test
  void aPartAlreadyDeliveredBeforeARestartIsNotSentAgain() {
    InMemoryReceiptStore store = new InMemoryReceiptStore();
    pollerWith(store).poll();
    feed.reviews.add(new ReviewRow(2, LocalDate.of(2026, 12, 13), "first"));
    // Before the restart the text went out but the acknowledgement of the row was not stored.
    store.save(
        FeedSource.REVIEWS,
        2,
        ai.tradepilot.notification.DeliveryReceipt.of(
            java.util.List.of(ai.tradepilot.notification.DeliveryReceipt.Part.TEXT)),
        1);

    pollerWith(store).poll();

    assertThat(channel.sent).isEmpty();
    assertThat(feed.cursors.get(FeedSource.REVIEWS).lastId()).isEqualTo(2);
    assertThat(store.size()).isZero();
  }
}
