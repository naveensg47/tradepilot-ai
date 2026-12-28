package ai.tradepilot.common.exchange;

import ai.tradepilot.common.domain.DerivativesStats;

/**
 * Port for the funding rate and open interest of the real market (ADR-0169), like the candles the
 * AI analyses (ADR-0034). The testnet's own figures say nothing about the market: few people trade
 * there and it always reports an open interest change of zero.
 */
public interface RealMarketStatsSource {

  /**
   * The latest funding rate and open interest of one instrument.
   *
   * @param symbol instrument symbol
   * @return the statistics; fields the exchange left out are {@code null}
   * @throws ExchangeException when the real market could not be read
   */
  DerivativesStats stats(String symbol);
}
