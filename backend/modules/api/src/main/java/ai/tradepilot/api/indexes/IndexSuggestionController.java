package ai.tradepilot.api.indexes;

import ai.tradepilot.indexes.IndexAdvisor;
import ai.tradepilot.indexes.IndexSuggestion;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The Nifty and Sensex page (ADR-0195): what each index waits for and every suggestion with its
 * paper result. Read only; there is no way to place an order here. Requires a signed-in user.
 */
@RestController
@RequestMapping("/api/v1/indexes")
public class IndexSuggestionController {

  private final IndexAdvisor advisor;

  /**
   * @param advisor the suggestions
   */
  public IndexSuggestionController(IndexAdvisor advisor) {
    this.advisor = advisor;
  }

  /**
   * Everything the page shows.
   *
   * @return the view
   */
  @GetMapping
  public IndexesView get() {
    return new IndexesView(
        advisor.enabled(),
        advisor.markets().stream().map(IndexSuggestionController::market).toList(),
        advisor.suggestions().stream().map(IndexSuggestionController::suggestion).toList());
  }

  /** Converts one index. */
  private static MarketDto market(IndexAdvisor.MarketView v) {
    return new MarketDto(
        v.market().key(),
        v.market().name(),
        v.market().lotSize(),
        v.last(),
        v.lastDay(),
        v.checkedAt(),
        v.buyAbove(),
        v.sellBelow(),
        v.note());
  }

  /** Converts one suggestion. */
  private static SuggestionDto suggestion(IndexSuggestion s) {
    return new SuggestionDto(
        s.id(),
        s.market(),
        s.signalDay(),
        s.side().name(),
        s.state().name(),
        s.stopPoints(),
        s.targetPoints(),
        s.lotSize(),
        s.entryDay(),
        s.entry(),
        s.stop(),
        s.target(),
        s.exitDay(),
        s.exit(),
        s.netPoints());
  }

  /**
   * The page.
   *
   * @param enabled whether suggestions are made
   * @param markets the indexes
   * @param suggestions every suggestion, newest first
   */
  public record IndexesView(
      boolean enabled, List<MarketDto> markets, List<SuggestionDto> suggestions) {}

  /**
   * One index.
   *
   * @param key stable name
   * @param name shown name
   * @param lotSize units in one futures lot
   * @param last newest price; {@code null} before the first read
   * @param lastDay trading day of that price
   * @param checkedAt when prices were last read
   * @param buyAbove a daily close above this makes a buy
   * @param sellBelow a daily close below this makes a sell
   * @param note what the newest check found
   */
  public record MarketDto(
      String key,
      String name,
      int lotSize,
      BigDecimal last,
      LocalDate lastDay,
      Instant checkedAt,
      BigDecimal buyAbove,
      BigDecimal sellBelow,
      String note) {}

  /**
   * One suggestion.
   *
   * @param id database id
   * @param market key of the index
   * @param signalDay day whose close started it
   * @param side {@code BUY} or {@code SELL}
   * @param state {@code WAITING}, {@code RUNNING}, {@code TARGET} or {@code STOPPED}
   * @param stopPoints points between entry and stop
   * @param targetPoints points between entry and target
   * @param lotSize units in one futures lot at the time
   * @param entryDay day it started
   * @param entry entry price
   * @param stop stop price
   * @param target target price
   * @param exitDay day it ended
   * @param exit price it ended at
   * @param netPoints points won or lost after costs
   */
  public record SuggestionDto(
      long id,
      String market,
      LocalDate signalDay,
      String side,
      String state,
      BigDecimal stopPoints,
      BigDecimal targetPoints,
      int lotSize,
      LocalDate entryDay,
      BigDecimal entry,
      BigDecimal stop,
      BigDecimal target,
      LocalDate exitDay,
      BigDecimal exit,
      BigDecimal netPoints) {}
}
