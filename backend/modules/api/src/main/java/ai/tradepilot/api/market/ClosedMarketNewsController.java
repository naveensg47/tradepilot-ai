package ai.tradepilot.api.market;

import ai.tradepilot.context.closed.ClosedMarketNews;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * The news card on both Homes (ADR-0212): big stories, and what they did while a market was shut.
 * Requires a signed-in user.
 */
@RestController
@RequestMapping("/api/v1/market/closed-news")
public class ClosedMarketNewsController {

  private final ClosedMarketNews news;

  /**
   * @param news puts the answer together
   */
  public ClosedMarketNewsController(ClosedMarketNews news) {
    this.news = news;
  }

  /**
   * What happened for some markets.
   *
   * @param markets keys, for example {@code NIFTY50,SENSEX}
   * @return stories and the shut markets
   */
  @GetMapping
  public ClosedMarketNews.View get(@RequestParam List<String> markets) {
    return news.of(markets);
  }
}
