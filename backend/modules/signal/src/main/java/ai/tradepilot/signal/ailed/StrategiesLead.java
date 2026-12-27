package ai.tradepilot.signal.ailed;

import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.exchange.ExchangeGateway;
import ai.tradepilot.common.strategy.AdoptedStrategies;
import java.util.Arrays;
import java.util.Collection;
import java.util.Set;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * Tells on which markets the adopted strategies lead (ADR-0144). There the AI looks for its own
 * trades less often, because in the past tests its own trades lost money after costs. Only on the
 * testnet: with the real account a strategy still needs the AI's yes and nothing changes.
 */
@Component
public class StrategiesLead {

  private static final Logger log = LoggerFactory.getLogger(StrategiesLead.class);

  private final StrategiesLeadSettings settings;
  private final ObjectProvider<AdoptedStrategies> adopted;
  private final ObjectProvider<ExchangeGateway> exchange;

  /**
   * @param settings the switch and how much slower the AI's own reads are
   * @param adopted the strategies in use; looked up late, because the research module needs the
   *     signal module first
   * @param exchange tells the testnet from the real account
   */
  public StrategiesLead(
      StrategiesLeadSettings settings,
      ObjectProvider<AdoptedStrategies> adopted,
      ObjectProvider<ExchangeGateway> exchange) {
    this.settings = settings;
    this.adopted = adopted;
    this.exchange = exchange;
  }

  /**
   * How many times longer the gaps between the AI's own reads are where strategies lead.
   *
   * @return at least 1
   */
  public int slower() {
    return settings.slower();
  }

  /**
   * The markets where a strategy is in use and may trade. A strategy on trial places no orders, so
   * it does not slow the AI down (ADR-0148). A failed lookup counts as none, so the AI then keeps
   * its usual pace.
   *
   * @param symbols the markets to look at
   * @return those the strategies lead
   */
  public Set<String> among(Collection<String> symbols) {
    if (!settings.enabled()) {
      return Set.of();
    }
    try {
      AdoptedStrategies strategies = adopted.getIfAvailable();
      ExchangeGateway account = exchange.getIfAvailable();
      if (strategies == null || account == null || !account.isTestnet()) {
        return Set.of();
      }
      return symbols.stream()
          .filter(symbol ->
              Arrays.stream(TradingStyle.values())
                  .anyMatch(style -> trades(strategies, symbol, style)))
          .collect(Collectors.toUnmodifiableSet());
    } catch (RuntimeException e) {
      log.warn("Could not look up the strategies in use; the AI keeps its usual pace", e);
      return Set.of();
    }
  }

  /** Whether the strategy of one market and style, if any, may place orders. */
  private static boolean trades(AdoptedStrategies strategies, String symbol, TradingStyle style) {
    return strategies
        .forSignals(symbol, style)
        .filter(s -> s.parts().stream().noneMatch(p -> strategies.onTrial(p.id())))
        .isPresent();
  }
}
