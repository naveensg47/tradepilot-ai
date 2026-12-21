package ai.tradepilot.marketdata;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.common.exchange.HistoricalCandleSource;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * The one place candles for analysis and charts are read from (ADR-0034, Strategy pattern): the
 * real market by default, or the trading exchange. The autopilot must judge the same chart the
 * trader watches; the Delta testnet's own gold candles barely trade and do not follow real gold.
 */
@Component
public class CandleFeed {

  private static final Logger log = LoggerFactory.getLogger(CandleFeed.class);

  /** Name stored for candles read from the trading exchange. */
  static final String EXCHANGE_NAME = "exchange";

  private final ExchangeGateway exchange;
  private final HistoricalCandleSource realMarket;
  private final AnalysisCandlesSettings.Source source;

  /**
   * @param exchange the trading exchange
   * @param realMarket real-market public candles
   * @param settings which one to read
   */
  @Autowired
  public CandleFeed(
      ExchangeGateway exchange,
      HistoricalCandleSource realMarket,
      AnalysisCandlesSettings settings) {
    this.exchange = exchange;
    this.realMarket = realMarket;
    this.source = settings.source();
    log.info(
        "Analysis and chart candles from {}",
        source == AnalysisCandlesSettings.Source.REAL_MARKET
            ? "the real market (" + realMarket.name() + ")"
            : "the trading exchange");
  }

  /**
   * A feed that reads the trading exchange, for tests and callers written before ADR-0034.
   *
   * @param exchange the trading exchange
   * @return the feed
   */
  public static CandleFeed exchangeOnly(ExchangeGateway exchange) {
    return new CandleFeed(
        exchange, null, new AnalysisCandlesSettings(AnalysisCandlesSettings.Source.EXCHANGE));
  }

  /**
   * Which source this feed reads, so the chart can say where its candles come from (R18, U03).
   *
   * @return the configured source
   */
  public AnalysisCandlesSettings.Source source() {
    return source;
  }

  /**
   * Loads candles with open time in {@code [from, to)}, oldest first. The last one may still be
   * forming; callers decide whether to keep it.
   *
   * @param symbol instrument symbol
   * @param timeframe candle size
   * @param from inclusive start
   * @param to exclusive end
   * @return candles, oldest first
   */
  public List<Candle> candles(String symbol, Timeframe timeframe, Instant from, Instant to) {
    return source == AnalysisCandlesSettings.Source.REAL_MARKET
        ? realMarket.getCandles(symbol, timeframe, from, to)
        : exchange.getCandles(symbol, timeframe, from, to);
  }

  /**
   * Short name of the source, stored per instrument and candle size so a change of source reloads
   * the stored history.
   *
   * @return for example {@code delta:api.india.delta.exchange} or {@code exchange}
   */
  public String name() {
    return source == AnalysisCandlesSettings.Source.REAL_MARKET ? realMarket.name() : EXCHANGE_NAME;
  }
}
