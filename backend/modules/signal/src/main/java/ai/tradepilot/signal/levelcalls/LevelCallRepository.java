package ai.tradepilot.signal.levelcalls;

import java.time.Instant;
import java.util.List;

/** Reads the level calls the AI made (Repository pattern). They live inside its stored verdicts. */
public interface LevelCallRepository {

  /**
   * The level calls on one instrument since a moment.
   *
   * @param symbol instrument
   * @param since earliest read
   * @return the calls, oldest first
   */
  List<MadeLevelCall> findSince(String symbol, Instant since);
}
