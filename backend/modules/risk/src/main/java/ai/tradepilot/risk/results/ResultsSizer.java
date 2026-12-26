package ai.tradepilot.risk.results;

import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.risk.discipline.TradeLedger;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Applies {@link ResultsSizeRule} to an account's closed trades (ADR-0138). Used by the pre-trade
 * gate and by the Home page.
 */
@Component
public class ResultsSizer {

  private static final Logger log = LoggerFactory.getLogger(ResultsSizer.class);

  /** Closed trades read per market: enough for each type's window and to replay the switches. */
  static final int LOOKBACK = 60;

  private final TradeLedger ledger;
  private final ResultsSizeSettings settings;

  /**
   * @param ledger the account's closed trades
   * @param settings the thresholds
   */
  public ResultsSizer(TradeLedger ledger, ResultsSizeSettings settings) {
    this.ledger = ledger;
    this.settings = settings;
  }

  /** Returns the thresholds in use. */
  public ResultsSizeSettings settings() {
    return settings;
  }

  /**
   * What the recent results say about one market and trade type.
   *
   * <p>If the trades cannot be read, nothing is cut: this rule is about using the money well, and
   * the safety limits do not depend on it.
   *
   * @param userId account owner
   * @param symbol market
   * @param style trade type, or {@code null} when unknown
   * @return the share of the usual size and what it is based on
   */
  public ResultsSize of(UUID userId, String symbol, TradingStyle style) {
    if (!settings.enabled()) {
      return ResultsSize.USUAL;
    }
    try {
      return ResultsSizeRule.judge(style, ledger.recentResults(userId, symbol, LOOKBACK), settings);
    } catch (RuntimeException e) {
      log.warn("Recent {} results unavailable; using the usual size: {}", symbol, e.getMessage());
      return ResultsSize.USUAL;
    }
  }

  /**
   * The same, next to the safety modes' cut: together they never go below the floor, so a losing
   * market in Recovery mode trades a quarter of its usual size, not less.
   *
   * @param userId account owner
   * @param symbol market
   * @param style trade type, or {@code null} when unknown
   * @param safetyShare the share the safety modes leave (ADR-0127), above 0 and at most 1
   * @return the share of the size the safety modes leave, and what it is based on
   */
  public ResultsSize of(UUID userId, String symbol, TradingStyle style, BigDecimal safetyShare) {
    ResultsSize size = of(userId, symbol, style);
    if (!size.cut()) {
      return size;
    }
    BigDecimal least = settings.floor().divide(safetyShare, 4, RoundingMode.UP);
    ResultsSize floored = size.withShare(size.share().max(least).min(BigDecimal.ONE));
    if (floored.cut()) {
      log.info(
          "Size by results: {} {} at {} of its size: {}",
          symbol,
          style,
          floored.share(),
          floored.why());
    }
    return floored;
  }
}
