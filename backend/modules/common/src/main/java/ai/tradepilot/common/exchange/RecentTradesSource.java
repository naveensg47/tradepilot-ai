package ai.tradepilot.common.exchange;

import ai.tradepilot.common.domain.TakerTrade;
import java.util.List;

/**
 * Port for the latest trades on an instrument's public tape (ADR-0079), read from the real market
 * like the candles the AI analyses (ADR-0034), never from the testnet where few people trade.
 */
public interface RecentTradesSource {

  /**
   * The newest trades the exchange returns, newest first; trades whose taker side is unknown are
   * left out.
   *
   * @param symbol instrument symbol
   * @return the trades, possibly empty
   */
  List<TakerTrade> recent(String symbol);
}
