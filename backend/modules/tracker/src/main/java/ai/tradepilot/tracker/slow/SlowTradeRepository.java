package ai.tradepilot.tracker.slow;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Persistence port of the slow practice trades (Repository pattern). */
public interface SlowTradeRepository {

  /**
   * The trader's switch.
   *
   * @return on or off, or empty when it was never changed
   */
  Optional<Boolean> findEnabled();

  /**
   * Stores the switch.
   *
   * @param enabled whether new trades may start
   * @param at when it was changed
   */
  void saveEnabled(boolean enabled, Instant at);

  /**
   * How far each instrument has been checked.
   *
   * @return one checkpoint per instrument seen so far, by symbol
   */
  List<SlowTradeCheckpoint> findCheckpoints();

  /**
   * Stores how far an instrument has been checked.
   *
   * @param checkpoint the newest candle checked
   */
  void saveCheckpoint(SlowTradeCheckpoint checkpoint);

  /**
   * The newest trade of an instrument, open or closed.
   *
   * @param symbol instrument
   * @return the trade, if there was one
   */
  Optional<SlowTrade> findNewest(String symbol);

  /**
   * Every trade, newest first. There is about one a week, so there is no paging.
   *
   * @return all trades
   */
  List<SlowTrade> findAll();

  /**
   * Stores a new trade, or the result of one already stored (told apart by its id).
   *
   * @param trade the trade
   * @return the trade with its id
   */
  SlowTrade save(SlowTrade trade);
}
