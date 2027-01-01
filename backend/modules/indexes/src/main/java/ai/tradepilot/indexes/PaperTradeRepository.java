package ai.tradepilot.indexes;

import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Stored paper trades. */
public interface PaperTradeRepository {

  /**
   * Stores a new trade.
   *
   * @param trade the trade, without an id
   * @return the stored trade, or empty when this signal already has one
   */
  Optional<PaperTrade> add(PaperTrade trade);

  /**
   * Stores new prices or the end of a trade.
   *
   * @param trade the trade
   */
  void update(PaperTrade trade);

  /**
   * Trades that are still running.
   *
   * @return oldest first
   */
  List<PaperTrade> open();

  /**
   * Trades opened in a period.
   *
   * @param from start, included
   * @param to end, not included
   * @return newest first
   */
  List<PaperTrade> between(Instant from, Instant to);
}
