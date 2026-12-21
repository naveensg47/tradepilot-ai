package ai.tradepilot.signal.live;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.mock;

import java.util.concurrent.*;
import org.junit.jupiter.api.Test;

class InFlightAnalysisTest {
  @Test
  void concurrentReadsShareOneAnswerWithoutBlockingOtherSymbols() throws Exception {
    var active = new InFlightAnalysis();
    var result = mock(LiveAnalysis.class);
    var ready = new CountDownLatch(1);
    var release = new CompletableFuture<LiveAnalysis>();
    try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
      var first =
          pool.submit(() ->
              active.run(
                  "BTC",
                  () -> {
                    ready.countDown();
                    return release.orTimeout(5, TimeUnit.SECONDS).join();
                  }));
      try {
        assertThat(ready.await(2, TimeUnit.SECONDS)).isTrue();
        assertThat(active.run("GOLD", () -> result)).isSameAs(result);
        var second =
            new FutureTask<>(() ->
                active.run(
                    "BTC",
                    () -> {
                      throw new AssertionError("duplicate");
                    }));
        var thread = Thread.ofPlatform().daemon(true).start(second);
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
        while (thread.getState() != Thread.State.WAITING
            && !second.isDone()
            && System.nanoTime() < until) Thread.sleep(1);
        assertThat(thread.getState()).isEqualTo(Thread.State.WAITING);
        release.complete(result);
        assertThat(second.get(2, TimeUnit.SECONDS)).isSameAs(result);
        assertThat(first.get(2, TimeUnit.SECONDS)).isSameAs(result);
      } finally {
        release.complete(result);
      }
    }
  }

  @Test
  void failureDoesNotPoisonNextRead() {
    var active = new InFlightAnalysis();
    assertThatThrownBy(() ->
            active.run(
                "BTC",
                () -> {
                  throw new IllegalArgumentException("bad");
                }))
        .isInstanceOf(IllegalArgumentException.class);
    var result = mock(LiveAnalysis.class);
    assertThat(active.run("BTC", () -> result)).isSameAs(result);
  }
}
