package ai.tradepilot.signal.rangetrial;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

/** The trial's switch, its results and the facts about trades it needs. */
public interface RangeTrialRepository {

  /**
   * The state of the switch.
   *
   * @param enabled whether new trades may start
   * @param parkedItself whether the trial switched itself off because it lost too much
   * @param changedAt when it was last changed; losses before it no longer count toward parking
   */
  record Switch(boolean enabled, boolean parkedItself, Instant changedAt) {}

  /**
   * How the trial's closed trades did, after fees.
   *
   * @param closed closed trades
   * @param won closed trades that made money
   * @param money total profit or loss
   * @param r the same total, in multiples of what each trade risked
   */
  record Results(int closed, int won, BigDecimal money, BigDecimal r) {}

  /**
   * The switch.
   *
   * @return its state, or empty when it was never changed
   */
  Optional<Switch> findSwitch();

  /**
   * Stores the switch.
   *
   * @param state the new state
   */
  void save(Switch state);

  /**
   * The results of the trial's testnet trades closed since a moment.
   *
   * @param since lower bound
   * @return the results; zeros when there were none
   */
  Results resultsSince(Instant since);

  /**
   * Whether any trade, of the AI or of any rule, is running or waiting on a market.
   *
   * @param symbol instrument
   * @return {@code true} while the market is taken
   */
  boolean marketTaken(String symbol);

  /**
   * How many trial trades are running or waiting for their entry.
   *
   * @return the count over all instruments
   */
  int open();

  /**
   * When the newest finished trial trade of a market ended.
   *
   * @param symbol instrument
   * @return the time, or empty when there was none
   */
  Optional<Instant> lastClosed(String symbol);
}
