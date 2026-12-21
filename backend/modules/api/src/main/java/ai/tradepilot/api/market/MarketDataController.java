package ai.tradepilot.api.market;

import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.context.MarketContextService;
import ai.tradepilot.marketdata.CandleQueryService;
import ai.tradepilot.marketdata.ConditionalOnMarketDataEnabled;
import ai.tradepilot.marketdata.InstrumentCatalog;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Market reference data for the Instrument detail page: contract specifications, candle history for
 * the chart and the funding/open-interest context. Public like prices (market data, no account
 * data).
 */
@RestController
@ConditionalOnMarketDataEnabled
@RequestMapping("/api/v1/market")
public class MarketDataController {

  /**
   * Timeframes the chart offers. 1m and 3m (R18, U03) come straight from the analysis feed, which
   * builds them natively, like every size that is not stored (ADR-0112).
   */
  static final Set<Timeframe> CHART_TIMEFRAMES =
      Set.of(
          Timeframe.M1,
          Timeframe.M3,
          Timeframe.M5,
          Timeframe.M15,
          Timeframe.H1,
          Timeframe.H4,
          Timeframe.D1);

  private final InstrumentCatalog instruments;
  private final CandleQueryService candles;
  private final MarketContextService context;

  /**
   * @param instruments contract specifications
   * @param candles chart candle history
   * @param context funding, open interest and news
   */
  public MarketDataController(
      InstrumentCatalog instruments, CandleQueryService candles, MarketContextService context) {
    this.instruments = instruments;
    this.candles = candles;
    this.context = context;
  }

  /**
   * Contract specifications of all followed instruments.
   *
   * @return one entry per instrument, in configured order
   */
  @GetMapping("/instruments")
  public List<InstrumentView> instruments() {
    return instruments.all().stream().map(InstrumentView::from).toList();
  }

  /**
   * Candle history for a chart.
   *
   * @param symbol instrument symbol, case-insensitive
   * @param timeframe one of 1m, 3m, 5m, 15m, 1h, 4h, 1d
   * @param limit number of candles, 1 to 1000
   * @return candles, oldest first
   */
  @GetMapping("/candles/{symbol}")
  public List<CandleView> candles(
      @PathVariable String symbol,
      @RequestParam(defaultValue = "1h") String timeframe,
      @RequestParam(defaultValue = "300") int limit) {
    Timeframe tf;
    try {
      tf = Timeframe.fromCode(timeframe);
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    }
    if (!CHART_TIMEFRAMES.contains(tf)) {
      throw new ResponseStatusException(
          HttpStatus.BAD_REQUEST, "Unsupported timeframe " + timeframe);
    }
    try {
      return candles.recent(symbol.toUpperCase(Locale.ROOT), tf, limit).stream()
          .map(CandleView::from)
          .toList();
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    }
  }

  /**
   * Where the chart's candles come from, so the chart can name its price source (R18, U03). Live
   * quotes always come from the trading account's own feed; candles may not (ADR-0034).
   *
   * @return the source code and a plain label
   */
  @GetMapping("/candle-source")
  public CandleSourceView candleSource() {
    return CandleSourceView.from(candles.source());
  }

  /**
   * Funding rate and open interest of one instrument.
   *
   * @param symbol instrument symbol, case-insensitive
   * @return the context; {@code available=false} when the exchange did not answer
   */
  @GetMapping("/context/{symbol}")
  public MarketContextView context(@PathVariable String symbol) {
    String normalised = symbol.toUpperCase(Locale.ROOT);
    return MarketContextView.from(normalised, context.derivatives(normalised).orElse(null));
  }

  /**
   * Recent headlines, the Fear and Greed Index and upcoming high-impact events for one instrument:
   * the same news the AI is given at the next candle close (ADR-0028). Served from memory; the
   * feeds are read on their own schedule.
   *
   * @param symbol instrument symbol, case-insensitive
   * @return the news, with empty lists when nothing is known
   */
  @GetMapping("/news/{symbol}")
  public NewsView news(@PathVariable String symbol) {
    String normalised = symbol.toUpperCase(Locale.ROOT);
    return NewsView.from(normalised, context.news(normalised));
  }
}
