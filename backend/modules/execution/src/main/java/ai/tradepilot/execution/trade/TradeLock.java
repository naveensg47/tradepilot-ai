package ai.tradepilot.execution.trade;

import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Supplier;
import org.springframework.stereotype.Component;

/**
 * One lock around every change to live trades made from the exchange's answers: a reconciliation
 * pass and each trade manager action. Without it the manager could take part of a position off
 * between reconciliation reading the position and comparing it with the trade, and report a
 * mismatch that is not there. Fair, so neither side waits behind the other for long.
 */
@Component
public class TradeLock {

  private final ReentrantLock lock = new ReentrantLock(true);

  /**
   * Runs work while holding the lock.
   *
   * @param work the work
   * @param <T> result type
   * @return its result
   */
  public <T> T call(Supplier<T> work) {
    lock.lock();
    try {
      return work.get();
    } finally {
      lock.unlock();
    }
  }

  /**
   * Runs work while holding the lock.
   *
   * @param work the work
   */
  public void run(Runnable work) {
    call(() -> {
      work.run();
      return null;
    });
  }
}
