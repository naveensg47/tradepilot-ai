package ai.tradepilot.common.exchange;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import java.time.Instant;
import java.util.List;

/**
 * Port for long candle history used by research (strategy search, Phase 3c, ADR-0029). It is kept
 * apart from {@link ExchangeGateway} on purpose: trading talks to the testnet, while history comes
 * from the real market's public candles, which go back further and are the prices the strategies
 * will eventually trade.
 */
public interface HistoricalCandleSource {

  /**
   * A short name of where the candles come from, stored with them, for example {@code
   * delta-india}.
   *
   * @return the source name
   */
  String name();

  /**
   * Loads candles with open time in {@code [from, to)}, oldest first; may return fewer when the
   * exchange has no older history. Includes the candle still forming when {@code to} is in the
   * future, so callers filter closed candles themselves.
   *
   * @param symbol instrument symbol
   * @param timeframe candle size
   * @param from inclusive start
   * @param to exclusive end
   * @return candles, oldest first
   */
  List<Candle> getCandles(String symbol, Timeframe timeframe, Instant from, Instant to);
}
