package ai.tradepilot.api.insights;

import ai.tradepilot.signal.ailed.AiLedSettings;
import ai.tradepilot.signal.ailed.ReadyTradeBook;
import java.util.List;
import java.util.Locale;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The ready trades the autopilot is watching (ADR-0039): what the AI expects may set up soon,
 * subject to admission checks. Requires a signed-in user, like the rest of AI Insights.
 */
@RestController
@RequestMapping("/api/v1/insights")
public class ReadyTradeController {

  private final AiLedSettings settings;
  private final ReadyTradeBook book;

  /**
   * @param book the ready trades
   */
  public ReadyTradeController(ReadyTradeBook book, AiLedSettings settings) {
    this.settings = settings;
    this.book = book;
  }

  /**
   * The ready trades still waiting.
   *
   * @param symbol one instrument, or every instrument when left out
   * @return the trades, oldest first per instrument
   */
  @GetMapping("/ready-trades")
  public List<ReadyTradeView> readyTrades(@RequestParam(required = false) String symbol) {
    return (symbol == null || symbol.isBlank()
            ? book.all()
            : book.waiting(symbol.toUpperCase(Locale.ROOT)))
        .stream().map(t -> ReadyTradeView.from(t, settings)).toList();
  }
}
