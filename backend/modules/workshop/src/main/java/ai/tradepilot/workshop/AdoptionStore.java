package ai.tradepilot.workshop;

import ai.tradepilot.common.domain.TradingStyle;
import java.time.Instant;
import java.util.List;

/** Stored adoptions. */
public interface AdoptionStore {

  /**
   * Every adoption of an account, ended ones too.
   *
   * @param account key of the account
   * @return newest first
   */
  List<Adoption> all(String account);

  /**
   * Puts a strategy in its place and ends the one that was there, both or neither.
   *
   * @param account key of the account
   * @param card the strategy
   * @param pastTest what its test said
   * @param at now
   */
  void adopt(String account, StrategyCard card, String pastTest, Instant at);

  /**
   * Ends the strategy of one place.
   *
   * @param account key of the account
   * @param market key of the market
   * @param type trade type
   * @param at now
   * @return {@code false} when the place was empty
   */
  boolean end(String account, String market, TradingStyle type, Instant at);
}
