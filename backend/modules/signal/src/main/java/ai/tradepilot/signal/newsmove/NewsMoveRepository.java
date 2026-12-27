package ai.tradepilot.signal.newsmove;

import ai.tradepilot.context.impact.NewsKind;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** The news trade's switch, what it saw at each release, and the facts about trades it needs. */
public interface NewsMoveRepository {

  /**
   * The state of the switch.
   *
   * @param enabled whether new trades may start
   * @param parkedItself whether the rule switched itself off because it lost too much
   * @param changedAt when it was last changed; losses before it no longer count toward parking
   */
  record Switch(boolean enabled, boolean parkedItself, Instant changedAt) {}

  /**
   * What the rule saw at one release.
   *
   * @param releasedAt when the news came out
   * @param kind which news
   * @param priceBefore last price before it, or {@code null} when unknown
   * @param priceAfter price 5 seconds after it, or {@code null} when unknown
   * @param movePct the first move in percent, or {@code null} when unknown
   * @param traded whether a trade was passed on to the safety checks
   * @param note what the rule did and why, in plain words
   */
  record Reading(
      Instant releasedAt,
      NewsKind kind,
      BigDecimal priceBefore,
      BigDecimal priceAfter,
      BigDecimal movePct,
      boolean traded,
      String note) {}

  /**
   * How the rule's closed trades did, after fees.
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
   * Stores what was seen at a release. Only the first reading of a release is kept.
   *
   * @param reading the reading
   */
  void add(Reading reading);

  /**
   * The newest readings.
   *
   * @param limit most readings returned
   * @return newest first
   */
  List<Reading> latest(int limit);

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
