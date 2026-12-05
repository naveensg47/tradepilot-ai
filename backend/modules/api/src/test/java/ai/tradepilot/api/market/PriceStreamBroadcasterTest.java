package ai.tradepilot.api.market;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.common.domain.Ticker;
import ai.tradepilot.common.exchange.StreamState;
import ai.tradepilot.marketdata.live.LivePrice;
import ai.tradepilot.marketdata.live.LivePriceService;
import ai.tradepilot.marketdata.live.PriceFeedStatus;
import ai.tradepilot.marketdata.live.PriceFeedStatusChangedEvent;
import ai.tradepilot.marketdata.live.TickerUpdatedEvent;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.AbstractExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Unit tests for {@link PriceStreamBroadcaster}. Emitters record what would be written to the
 * browser, and the sender runs tasks inline so assertions need no waiting.
 */
class PriceStreamBroadcasterTest {

  private static final Instant NOW = Instant.parse("2026-12-05T12:00:00Z");

  private final LivePriceService prices = mock(LivePriceService.class);
  private final List<RecordingEmitter> created = new ArrayList<>();
  private PriceStreamBroadcaster broadcaster;

  @BeforeEach
  void setUp() {
    when(prices.status()).thenReturn(new PriceFeedStatus(StreamState.CONNECTED, NOW, NOW));
    when(prices.symbols()).thenReturn(List.of("BTCUSD"));
    when(prices.latestAll()).thenReturn(List.of(new LivePrice(ticker("67000"), false)));
    when(prices.isStale(any())).thenReturn(false);
    broadcaster =
        new PriceStreamBroadcaster(
            prices,
            () -> {
              RecordingEmitter emitter = new RecordingEmitter();
              created.add(emitter);
              return emitter;
            },
            new InlineExecutor());
  }

  @Test
  void newSubscriberGetsStatusThenSnapshot() {
    broadcaster.subscribe();

    assertThat(created.getFirst().events)
        .hasSize(2)
        .satisfies(events -> {
          assertThat(events.get(0)).startsWith("event:status").contains("CONNECTED");
          assertThat(events.get(1)).startsWith("event:ticker").contains("67000");
        });
  }

  @Test
  void broadcastsTicksAndStatusToEverySubscriber() {
    broadcaster.subscribe();
    broadcaster.subscribe();

    broadcaster.onTicker(new TickerUpdatedEvent(ticker("67100")));
    broadcaster.onStatus(
        new PriceFeedStatusChangedEvent(new PriceFeedStatus(StreamState.RECONNECTING, NOW, NOW)));

    for (RecordingEmitter emitter : created) {
      assertThat(emitter.events).hasSize(4);
      assertThat(emitter.events.get(2)).startsWith("event:ticker").contains("67100");
      assertThat(emitter.events.get(3)).contains("RECONNECTING");
    }
  }

  @Test
  void dropsSubscribersWhoseConnectionFailed() {
    broadcaster.subscribe();
    created.getFirst().failing = true;

    broadcaster.onTicker(new TickerUpdatedEvent(ticker("67100")));

    assertThat(broadcaster.subscriberCount()).isZero();
  }

  @Test
  void limitsOpenStreams() {
    for (int i = 0; i < PriceStreamBroadcaster.MAX_SUBSCRIBERS; i++) {
      broadcaster.subscribe();
    }

    assertThatThrownBy(broadcaster::subscribe).isInstanceOf(ResponseStatusException.class);
  }

  private static Ticker ticker(String price) {
    BigDecimal value = new BigDecimal(price);
    return new Ticker("BTCUSD", value, value, value, value, value, NOW);
  }

  /** Captures each event as the text a browser would receive (objects rendered by toString). */
  private static final class RecordingEmitter extends SseEmitter {
    final List<String> events = new ArrayList<>();
    boolean failing;

    @Override
    public void send(SseEventBuilder builder) throws IOException {
      if (failing) {
        throw new IOException("broken pipe");
      }
      events.add(
          builder.build().stream()
              .map(part -> String.valueOf(part.getData()))
              .collect(Collectors.joining()));
    }
  }

  /** Runs tasks on the calling thread. */
  private static final class InlineExecutor extends AbstractExecutorService {
    @Override
    public void execute(Runnable command) {
      command.run();
    }

    @Override
    public void shutdown() {}

    @Override
    public List<Runnable> shutdownNow() {
      return List.of();
    }

    @Override
    public boolean isShutdown() {
      return false;
    }

    @Override
    public boolean isTerminated() {
      return false;
    }

    @Override
    public boolean awaitTermination(long timeout, TimeUnit unit) {
      return true;
    }
  }
}
