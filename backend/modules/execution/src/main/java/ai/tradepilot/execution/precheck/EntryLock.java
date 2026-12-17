package ai.tradepilot.execution.precheck;

import ai.tradepilot.execution.autopilot.TradingProperties;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * One entry at a time per account (ADR-0075). The pre-trade check reads the account's open trades,
 * decides, and only afterwards records the new trade (the stored check in paper mode, the {@code
 * PLACING} row in exchange mode). Signals for BTC and gold, or a ready trade and a fresh read of
 * the same market, arrive on separate threads; without this lock both could read the same open
 * trades and both be allowed, going over the shared risk cap or opening the same market twice.
 *
 * <p>The lock is per account, so one account's entry never waits for another's, and fair, so
 * entries are admitted in the order they arrived. It lives in this process only: the app runs as
 * one instance (ADR-0001). The database keeps one live trade per market as a backstop (V42).
 */
@Component
public class EntryLock {

  private static final Logger log = LoggerFactory.getLogger(EntryLock.class);

  private final Map<UUID, ReentrantLock> locks = new ConcurrentHashMap<>();
  private final Duration wait;

  /**
   * @param properties {@code tradepilot.trading.entry-lock-wait}: how long an entry waits for the
   *     account's previous entry to finish
   */
  @Autowired
  public EntryLock(TradingProperties properties) {
    this(properties.entryLockWait());
  }

  /**
   * @param wait how long an entry waits for the account's previous entry to finish
   */
  EntryLock(Duration wait) {
    this.wait = wait;
  }

  /**
   * Runs one account's admission with no other admission of that account running at the same time.
   *
   * @param userId account
   * @param work the check, its record and, in exchange mode, the order
   * @return {@code true} when the work ran; {@code false} when the account's previous entry was
   *     still running after the wait (the entry is skipped: by then its signal is stale anyway)
   */
  public boolean runExclusive(UUID userId, Runnable work) {
    ReentrantLock lock = locks.computeIfAbsent(userId, u -> new ReentrantLock(true));
    boolean held;
    try {
      held = lock.tryLock(wait.toMillis(), TimeUnit.MILLISECONDS);
    } catch (InterruptedException e) {
      Thread.currentThread().interrupt();
      log.warn("Entry for user {} interrupted while waiting for the previous one", userId);
      return false;
    }
    if (!held) {
      log.warn(
          "Entry for user {} skipped: the previous entry was still running after {} s",
          userId,
          wait.toSeconds());
      return false;
    }
    try {
      work.run();
      return true;
    } finally {
      lock.unlock();
    }
  }
}
