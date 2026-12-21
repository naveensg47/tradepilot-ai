package ai.tradepilot.signal.live;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/** Share only concurrent manual reads. The existing age-based cache owns completed results. */
final class InFlightAnalysis {
  private final ConcurrentHashMap<String, CompletableFuture<LiveAnalysis>> active =
      new ConcurrentHashMap<>();

  LiveAnalysis run(String symbol, Supplier<LiveAnalysis> compute) {
    var own = new CompletableFuture<LiveAnalysis>();
    var running = active.putIfAbsent(symbol, own);
    if (running != null) {
      try {
        return running.join();
      } catch (CompletionException failure) {
        if (failure.getCause() instanceof RuntimeException cause) throw cause;
        if (failure.getCause() instanceof Error cause) throw cause;
        throw failure;
      }
    }
    try {
      var result = compute.get();
      own.complete(result);
      return result;
    } catch (RuntimeException | Error failure) {
      own.completeExceptionally(failure);
      throw failure;
    } finally {
      active.remove(symbol, own);
    }
  }
}
