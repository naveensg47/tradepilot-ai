package ai.tradepilot.workshop;

import java.time.Instant;
import java.util.List;

/** Stored league members and their trades. Trades are only ever added. */
public interface LeagueStore {

  /**
   * Every member of an account's league, those that left too.
   *
   * @param account key of the account
   * @return oldest member first
   */
  List<LeagueMember> members(String account);

  /**
   * Adds a strategy; one that is or was a member stays as it is.
   *
   * @param account key of the account
   * @param card the strategy
   * @param at now
   * @return whether it was added
   */
  boolean join(String account, StrategyCard card, Instant at);

  /**
   * Ends a membership.
   *
   * @param id the member
   * @param at now
   */
  void leave(long id, Instant at);

  /**
   * Adds finished trades; known ones stay as they are.
   *
   * @param id the member
   * @param trades the trades
   */
  void add(long id, List<PlayedTrade> trades);
}
