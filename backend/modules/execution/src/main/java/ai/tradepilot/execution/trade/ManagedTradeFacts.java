package ai.tradepilot.execution.trade;

import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.execution.manager.TradeManagement;
import ai.tradepilot.execution.manager.TradeManagementRepository;
import ai.tradepilot.signal.ask.OpenTradeFacts;
import java.math.BigDecimal;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;

/**
 * Describes the trader's running trades for a question to the AI (ADR-0125).
 *
 * <p>Prices are the ones on the exchange, because those are the lines on the chart. The testnet can
 * trade some points away from the real market the AI reads (ADR-0113), so that gap is given too;
 * without it the AI would compare a testnet stop with a real-market level.
 */
@Component
public class ManagedTradeFacts implements OpenTradeFacts {

  private final TradeRepository trades;
  private final TradeManagementRepository management;

  /**
   * @param trades stored trades
   * @param management where each open trade stands
   */
  public ManagedTradeFacts(TradeRepository trades, TradeManagementRepository management) {
    this.trades = trades;
    this.management = management;
  }

  /** {@inheritDoc} */
  @Override
  public String describe(UUID userId, String symbol) {
    StringBuilder text = new StringBuilder(256);
    trades.findLive().stream()
        .filter(t -> t.userId().equals(userId) && t.symbol().equals(symbol))
        .forEach(t -> describe(text, t));
    return text.toString();
  }

  /** One trade on one line. */
  private void describe(StringBuilder text, ManagedTrade t) {
    boolean open = t.status() == TradeStatus.OPEN;
    text.append("- ").append(t.direction());
    if (open && t.entryPrice() != null) {
      text.append(" opened at ").append(plain(t.entryPrice()));
    } else {
      text.append(" waiting to be filled at ").append(plain(t.plannedEntry()));
    }
    Optional<TradeManagement> plan = open ? management.find(t.id()) : Optional.empty();
    text.append(", stop now ")
        .append(plain(plan.map(TradeManagement::stopNow).orElse(t.stopPrice())));
    plan.ifPresent(m -> {
      text.append(", target 1 ").append(plain(m.target1()));
      if (m.target2() != null) {
        text.append(", target 2 ").append(plain(m.target2()));
      }
    });
    BigDecimal last = plan.map(TradeManagement::runnerTarget).orElse(t.takeProfitPrice());
    text.append(", final target ").append(plain(last));
    plan.ifPresent(m -> text.append(", stage ").append(m.stage()));
    if (trades.venueOf(t.id()) == ExchangeVenue.TESTNET) {
      text.append(". Practice account");
      trades
          .priceShiftOf(t.id())
          .filter(shift -> shift.signum() != 0)
          .ifPresent(shift ->
              text.append("; its prices are ")
                  .append(plain(shift.abs()))
                  .append(shift.signum() > 0 ? " points above" : " points below")
                  .append(" the real market's"));
    }
    text.append('\n');
  }

  /** A price without trailing zeros. */
  private static String plain(BigDecimal price) {
    return price.stripTrailingZeros().toPlainString();
  }
}
