package ai.tradepilot.risk.discipline;

import java.time.Clock;
import java.util.UUID;
import java.util.concurrent.locks.ReentrantLock;
import org.springframework.stereotype.Component;

/**
 * One lock shared by the kill switch and new exchange entries (ADR-0069). The kill switch marks the
 * account killed, then holds the lock while it closes, cancels and verifies; an entry takes the
 * lock, checks the kill and only then sends its order. So an entry either finishes before the kill
 * looks at the exchange (and is closed by it) or sees the kill and is not sent.
 */
@Component
public class KillGate implements EntryGuard {

  private final ReentrantLock lock = new ReentrantLock();
  private final DisciplineEngine engine;
  private final Clock clock;

  /**
   * @param engine reads whether the account is killed
   * @param clock time source
   */
  public KillGate(DisciplineEngine engine, Clock clock) {
    this.engine = engine;
    this.clock = clock;
  }

  /** {@inheritDoc} */
  @Override
  public boolean runIfNotKilled(UUID userId, Runnable entry) {
    lock.lock();
    try {
      if (engine.profile(userId).isKilled(clock.instant())) {
        return false;
      }
      entry.run();
      return true;
    } finally {
      lock.unlock();
    }
  }

  /**
   * Runs the kill switch's exchange actions with no entry in flight.
   *
   * @param actions closes, cancels and verifies
   */
  void exclusive(Runnable actions) {
    lock.lock();
    try {
      actions.run();
    } finally {
      lock.unlock();
    }
  }
}
