package ai.tradepilot.exchange.delta;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.exchange.delta.ChannelSubscriptionPlan.Feed;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Unit tests for {@link ChannelSubscriptionPlan}: order, fallback names and results. */
class ChannelSubscriptionPlanTest {

  private final Feed ticker = new Feed("full ticker", List.of("v2/ticker", "ticker"), true);
  private final Feed book = new Feed("best bid/ask", List.of("l1_orderbook", "ob_l1"), false);
  private final ChannelSubscriptionPlan plan = new ChannelSubscriptionPlan(List.of(ticker, book));

  @Test
  void offersOneChannelAtATimeUntilItIsAnswered() {
    assertThat(plan.next()).contains("v2/ticker");
    assertThat(plan.next()).isEmpty();
    assertThat(plan.awaitingChannel()).isEqualTo("v2/ticker");

    plan.accepted();

    assertThat(plan.next()).contains("l1_orderbook");
  }

  @Test
  void triesTheNextNameAfterARefusal() {
    plan.next();
    plan.accepted();
    plan.next();
    plan.refused();

    assertThat(plan.next()).contains("ob_l1");
    plan.accepted();

    assertThat(plan.isDone()).isTrue();
    assertThat(plan.results())
        .extracting(ChannelSubscriptionPlan.Result::channel)
        .containsExactly("v2/ticker", "ob_l1");
  }

  @Test
  void givesAFeedUpWhenEveryNameIsRefused() {
    plan.next();
    plan.accepted();
    plan.next();
    plan.refused();
    plan.next();
    plan.refused();

    assertThat(plan.isDone()).isTrue();
    assertThat(plan.next()).isEmpty();
    assertThat(plan.results().getLast().subscribed()).isFalse();
  }

  @Test
  void ignoresAnswersWhenNothingIsPending() {
    plan.accepted();
    plan.refused();

    assertThat(plan.next()).contains("v2/ticker");
    assertThat(plan.results()).isEmpty();
  }
}
