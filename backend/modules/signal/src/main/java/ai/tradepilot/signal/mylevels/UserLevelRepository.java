package ai.tradepilot.signal.mylevels;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** Port: storage of the trader's chart levels (table {@code user_level}, ADR-0111). */
public interface UserLevelRepository {

  /**
   * Every level of one trader, by instrument then price.
   *
   * @param userId the trader
   * @return the levels
   */
  List<UserLevel> findAll(UUID userId);

  /**
   * One level of one trader.
   *
   * @param userId the trader
   * @param id the level
   * @return the level, or empty when it is not theirs or does not exist
   */
  Optional<UserLevel> find(UUID userId, long id);

  /**
   * How many levels a trader has on one instrument.
   *
   * @param userId the trader
   * @param symbol instrument
   * @return the count
   */
  int count(UUID userId, String symbol);

  /**
   * Stores a new level.
   *
   * @param userId the trader
   * @param symbol instrument
   * @param price the level
   * @param note label, or {@code null}
   * @param at now
   * @return the stored level
   */
  UserLevel insert(UUID userId, String symbol, BigDecimal price, String note, Instant at);

  /**
   * Moves or relabels a level; a moved level may alert again at once.
   *
   * @param userId the trader
   * @param id the level
   * @param price the new price
   * @param note the new label, or {@code null}
   * @param at now
   * @return the level after the change, or empty when it is not theirs
   */
  Optional<UserLevel> update(UUID userId, long id, BigDecimal price, String note, Instant at);

  /**
   * Removes a level.
   *
   * @param userId the trader
   * @param id the level
   * @return {@code true} when a level was removed
   */
  boolean delete(UUID userId, long id);

  /**
   * Records that price reached a level.
   *
   * @param id the level
   * @param at when
   */
  void markReached(long id, Instant at);
}
