package ai.tradepilot.signal.adopted;

import ai.tradepilot.common.exchange.ExchangeVenue;
import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;

/** Facts about real trades the adopted strategies need (Repository pattern, ADR-0136). */
public interface StrategyTrades {

  /**
   * What the trades of one adopted strategy came to.
   *
   * @param adoptedStrategyId the adoption
   * @param open trades waiting for their entry or running now
   * @param closed finished trades
   * @param wins finished trades with a profit after fees
   * @param pnl profit or loss of the finished trades after fees, in dollars
   */
  record Result(long adoptedStrategyId, int open, int closed, int wins, BigDecimal pnl) {}

  /**
   * Whether a trade holds or is entering a market. The sideways trial's trade does not count: it is
   * closed when another trade is ready (ADR-0173).
   *
   * @param symbol instrument
   * @return {@code true} while the market is taken
   */
  boolean marketTaken(String symbol);

  /**
   * The results of some adoptions, with the trades the same strategy made when it was in use
   * before.
   *
   * @param adoptedStrategyIds adoption ids
   * @param venue which Delta account's trades (ADR-0153)
   * @return one entry per adoption that has traded
   */
  List<Result> results(Collection<Long> adoptedStrategyIds, ExchangeVenue venue);
}
