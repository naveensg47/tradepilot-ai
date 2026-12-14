package ai.tradepilot.risk.shared;

import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.risk.discipline.TradeLedger.OpenTrade;
import java.math.BigDecimal;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Applies {@link SharedRiskRule} with the configured settings and the measured correlations
 * (ADR-0061). Used by the pre-trade gate.
 */
@Component
public class SharedRiskCap {

  private static final Logger log = LoggerFactory.getLogger(SharedRiskCap.class);

  private final SharedRiskSettings settings;
  private final Comovement comovement;

  /**
   * @param settings threshold and cap
   * @param comovement recent correlations
   */
  public SharedRiskCap(SharedRiskSettings settings, Comovement comovement) {
    this.settings = settings;
    this.comovement = comovement;
  }

  /**
   * The risk a new trade may take next to the account's open trades.
   *
   * @param symbol the new trade's instrument
   * @param direction its side
   * @param risk the risk it would otherwise get, in percent
   * @param perTrade the account's per-trade risk, in percent
   * @param open the account's open trades
   * @return the risk to use, with the reason when it was lowered
   */
  public SharedRiskRule.Result cap(
      String symbol,
      Direction direction,
      BigDecimal risk,
      BigDecimal perTrade,
      List<OpenTrade> open) {
    if (!settings.enabled() || open.isEmpty()) {
      return new SharedRiskRule.Result(risk, null);
    }
    SharedRiskRule.Result r =
        SharedRiskRule.apply(symbol, direction, risk, perTrade, open, comovement, settings);
    if (r.applied()) {
      log.info("Shared risk cap {} {}: {}", symbol, direction, r.why());
    }
    return r;
  }
}
