package ai.tradepilot.signal.hours;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;

/** The switch of gold's night return and the facts about its trades it needs. */
public interface HourTradeRepository {

  /**
   * The state of the switch.
   *
   * @param enabled whether new orders may start
   * @param parkedItself whether the rule switched itself off because it lost too much
   * @param changedAt when it was last changed; losses before it no longer count toward parking
   */
  record Switch(boolean enabled, boolean parkedItself, Instant changedAt) {}

  /**
   * How the rule's closed testnet trades did, after fees.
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
   * The results of the rule's testnet trades closed since a moment.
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
}
