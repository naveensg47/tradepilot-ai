package ai.tradepilot.api.insights;

import ai.tradepilot.common.domain.Instrument;
import ai.tradepilot.marketdata.InstrumentCatalog;
import ai.tradepilot.signal.pipeline.MarketClosure;
import ai.tradepilot.signal.pipeline.MarketHours;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Which markets are closed right now, so AI Insights can say it once instead of listing every
 * candle the AI did not read (ADR-0119, amendment 1). Requires a signed-in user, like the rest of
 * AI Insights.
 */
@RestController
@RequestMapping("/api/v1/insights")
public class MarketClosureController {

  private final InstrumentCatalog instruments;
  private final MarketHours hours;
  private final Clock clock;

  /**
   * @param instruments the followed markets
   * @param hours weekends, the weekend pause and holidays
   * @param clock time source
   */
  public MarketClosureController(InstrumentCatalog instruments, MarketHours hours, Clock clock) {
    this.instruments = instruments;
    this.hours = hours;
    this.clock = clock;
  }

  /**
   * The followed markets that are closed now.
   *
   * @return one entry per closed market; empty when all are open
   */
  @GetMapping("/closures")
  public List<MarketClosure> closures() {
    Instant now = clock.instant();
    return instruments.all().stream()
        .map(Instrument::symbol)
        .flatMap(symbol -> hours.closure(symbol, now).stream())
        .toList();
  }
}
