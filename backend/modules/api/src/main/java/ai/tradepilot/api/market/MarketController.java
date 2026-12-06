package ai.tradepilot.api.market;

import ai.tradepilot.marketdata.live.LivePriceService;
import java.util.List;
import java.util.Locale;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

/**
 * Read-only market endpoints. Thin by design: each method delegates to {@link LivePriceService} or
 * {@link PriceStreamBroadcaster} and maps the result to a view record.
 *
 * <p>Picked up by component scanning; present only while live prices are enabled.
 *
 * <p>Unauthenticated in Phase 1 because prices are public data; JWT arrives with user accounts.
 */
@RestController
@ConditionalOnProperty(
    prefix = "tradepilot.marketdata.live",
    name = "enabled",
    havingValue = "true",
    matchIfMissing = true)
@RequestMapping("/api/v1/market")
public class MarketController {

  private final LivePriceService prices;
  private final PriceStreamBroadcaster broadcaster;

  /**
   * @param prices live price service
   * @param broadcaster server-sent event hub
   */
  public MarketController(LivePriceService prices, PriceStreamBroadcaster broadcaster) {
    this.prices = prices;
    this.broadcaster = broadcaster;
  }

  /**
   * Latest price of every followed instrument.
   *
   * @return prices in configured order; instruments without a price yet are left out
   */
  @GetMapping("/tickers")
  public List<TickerView> tickers() {
    return prices.latestAll().stream().map(TickerView::from).toList();
  }

  /**
   * Latest price of one instrument.
   *
   * @param symbol instrument symbol, case-insensitive
   * @return the price
   * @throws ResponseStatusException 404 (as RFC 7807 problem details) if no price is cached
   */
  @GetMapping("/tickers/{symbol}")
  public TickerView ticker(@PathVariable String symbol) {
    String normalised = symbol.toUpperCase(Locale.ROOT);
    return prices
        .latest(normalised)
        .map(TickerView::from)
        .orElseThrow(() ->
            new ResponseStatusException(HttpStatus.NOT_FOUND, "No live price for " + normalised));
  }

  /**
   * Health of the live feed.
   *
   * @return current status
   */
  @GetMapping("/status")
  public FeedStatusView status() {
    return FeedStatusView.from(prices.status(), prices.symbols());
  }

  /**
   * Opens a server-sent event stream: a {@code status} and one {@code ticker} event per instrument
   * immediately, then every update as it happens.
   *
   * @return the open stream
   */
  @GetMapping(path = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
  public SseEmitter stream() {
    return broadcaster.subscribe();
  }
}
