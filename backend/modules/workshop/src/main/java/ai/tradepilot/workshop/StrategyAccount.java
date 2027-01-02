package ai.tradepilot.workshop;

import java.time.Instant;
import java.util.List;
import java.util.function.Consumer;

/**
 * What a broker account must offer to get the strategy tools (ADR-0201). Implement it in the
 * account's own module and register it as a Spring component: search, checks, adopting, the league
 * and their screens then work for it.
 */
public interface StrategyAccount {

  /**
   * One market of the account.
   *
   * @param key stable name, for example {@code NIFTY50}
   * @param name shown name
   */
  record Market(String key, String name) {}

  /**
   * The money every strategy of the league starts with and puts at risk on each trade.
   *
   * @param currency {@code INR} or {@code USD}
   * @param start money at the start
   * @param perTrade money at risk on each trade
   */
  record Stake(String currency, double start, double perTrade) {}

  /**
   * One strategy tried on past prices.
   *
   * @param card the strategy
   * @param trades its finished trades, oldest first
   * @param from start of the prices it could trade on
   * @param to end of those prices
   */
  record Try(StrategyCard card, List<PlayedTrade> trades, Instant from, Instant to) {}

  /**
   * A rule the account trades where the trader picked nothing.
   *
   * @param card the strategy
   * @param pastTest what past prices said, in plain words
   */
  record BuiltIn(StrategyCard card, String pastTest) {}

  /** Every strategy worth trying, ready to be played one after another. */
  interface Tries {

    /**
     * Start of the longest price history used.
     *
     * @return the moment
     */
    Instant from();

    /**
     * End of the price history.
     *
     * @return the moment
     */
    Instant to();

    /**
     * Plays them all. Also the losing ones must be handed over: the comparison with luck counts
     * every try.
     *
     * @param consumer receives each try
     */
    void each(Consumer<Try> consumer);
  }

  /**
   * Stable name of the account, used in addresses and in the database.
   *
   * @return for example {@code zerodha}
   */
  String key();

  /**
   * Its markets.
   *
   * @return in the order they are shown
   */
  List<Market> markets();

  /**
   * The league's money.
   *
   * @return start and risk per trade
   */
  Stake stake();

  /**
   * Whether the workshop searches and adopts for this account. An account with tools of its own
   * (Delta, ADR-0030 and ADR-0136) answers no and uses only the league.
   *
   * @return whether {@link #tries} works
   */
  default boolean searches() {
    return true;
  }

  /**
   * The account's own rules, at most one per market and trade type.
   *
   * @return the rules, empty for an account without any
   */
  default List<BuiltIn> builtIns() {
    return List.of();
  }

  /**
   * Loads past prices and prepares the strategies.
   *
   * @param progress receives short progress lines
   * @return the tries
   */
  default Tries tries(Consumer<String> progress) {
    throw new UnsupportedOperationException(key() + " has no search here");
  }

  /**
   * Strategies that belong in the league whatever a search finds: those the account trades now.
   *
   * @return the strategies
   */
  List<StrategyCard> regulars();

  /**
   * Strategies worth a place in the league while there is room, for an account whose search is not
   * part of the workshop. The finds of {@link #tries} join by themselves.
   *
   * @return best first
   */
  default List<StrategyCard> hopefuls() {
    return List.of();
  }

  /**
   * The trades a strategy would have made since a moment, on prices it could not know then.
   *
   * @param card the strategy
   * @param since only signals after this count
   * @return finished trades, oldest first
   */
  List<PlayedTrade> playSince(StrategyCard card, Instant since);
}
