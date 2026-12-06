package ai.tradepilot.marketdata.live;

import ai.tradepilot.common.domain.Ticker;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

/**
 * Holds the most recent ticker per symbol (repository pattern). The Redis implementation lets every
 * instance and, later, every split-out service read the same prices.
 */
public interface LatestPriceStore {

  /**
   * Replaces the cached ticker of {@code ticker.symbol()}.
   *
   * @param ticker new snapshot
   */
  void save(Ticker ticker);

  /**
   * Looks up the cached ticker of one symbol.
   *
   * @param symbol instrument symbol
   * @return the ticker, or empty if none is cached or it expired
   */
  Optional<Ticker> find(String symbol);

  /**
   * Looks up several symbols in one round trip.
   *
   * @param symbols instrument symbols
   * @return cached tickers in the order of {@code symbols}; missing ones are skipped
   */
  List<Ticker> findAll(Collection<String> symbols);
}
