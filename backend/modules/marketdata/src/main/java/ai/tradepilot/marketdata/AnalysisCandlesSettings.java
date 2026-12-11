package ai.tradepilot.marketdata;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Where the candles that are analysed and charted come from, bound from {@code
 * tradepilot.marketdata.analysis-candles.*} (ADR-0034). Orders always go to the trading exchange
 * ({@code tradepilot.exchange.delta.base-url}); this only chooses what the autopilot <i>reads</i>.
 *
 * @param source {@code REAL_MARKET} (default): Delta India's public real-market candles, the same
 *     prices a trader sees; {@code EXCHANGE}: the trading exchange's own candles (on the testnet
 *     these are thin and do not follow the real market)
 */
@ConfigurationProperties("tradepilot.marketdata.analysis-candles")
public record AnalysisCandlesSettings(@DefaultValue("REAL_MARKET") Source source) {

  /** Fills in the default. */
  public AnalysisCandlesSettings {
    if (source == null) {
      source = Source.REAL_MARKET;
    }
  }

  /** The candle sources. */
  public enum Source {
    /** Real-market public candles (the strategy lab's history host). */
    REAL_MARKET,
    /** The trading exchange's candles (testnet when trading on testnet). */
    EXCHANGE
  }
}
