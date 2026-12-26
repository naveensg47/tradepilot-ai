package ai.tradepilot.api.autopilot;

import ai.tradepilot.common.domain.Instrument;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.marketdata.InstrumentCatalog;
import ai.tradepilot.risk.results.ResultsSize;
import ai.tradepilot.risk.results.ResultsSizer;
import java.math.BigDecimal;
import java.security.Principal;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Which markets and trade types trade smaller because they lost lately (ADR-0138), for the line on
 * Home. Read-only; requires a signed-in user.
 */
@RestController
@RequestMapping("/api/v1/autopilot/size-by-results")
public class SizeByResultsController {

  private final InstrumentCatalog instruments;
  private final ResultsSizer sizer;

  /**
   * @param instruments the markets traded
   * @param sizer the rule the pre-trade gate uses
   */
  public SizeByResultsController(InstrumentCatalog instruments, ResultsSizer sizer) {
    this.instruments = instruments;
    this.sizer = sizer;
  }

  /**
   * One row per market and trade type.
   *
   * @param principal signed-in user
   * @return whether the rule is on, and what each market and type gets before any safety mode
   */
  @GetMapping
  public SizeByResultsView get(Principal principal) {
    UUID user = Accounts.of(principal);
    List<SizeRow> rows =
        instruments.all().stream()
            .map(Instrument::symbol)
            .flatMap(symbol ->
                Arrays.stream(TradingStyle.values())
                    .map(style -> SizeRow.of(symbol, style, sizer.of(user, symbol, style))))
            .toList();
    return new SizeByResultsView(sizer.settings().enabled(), rows);
  }

  /**
   * The view.
   *
   * @param enabled whether the rule is on
   * @param rows one row per market and trade type
   */
  public record SizeByResultsView(boolean enabled, List<SizeRow> rows) {}

  /**
   * One market and trade type.
   *
   * @param symbol market
   * @param style SCALP, INTRADAY or SWING
   * @param share share of the usual size, 1 when nothing is cut
   * @param basis TYPE when judged by its own trades, MARKET by all of the market's, TOO_FEW when
   *     there are not enough to judge
   * @param trades newest closed trades the average covers
   * @param winners how many of them made money after fees
   * @param averageR their average result per unit of money risked, or {@code null} without trades
   */
  public record SizeRow(
      String symbol,
      TradingStyle style,
      BigDecimal share,
      ResultsSize.Basis basis,
      int trades,
      int winners,
      BigDecimal averageR) {

    /** Builds a row from the rule's answer. */
    static SizeRow of(String symbol, TradingStyle style, ResultsSize r) {
      return new SizeRow(
          symbol, style, r.share(), r.basis(), r.trades(), r.winners(), r.averageR());
    }
  }
}
