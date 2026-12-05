package ai.tradepilot.common.domain;

import java.math.BigDecimal;
import java.util.Objects;

/**
 * Contract specification of a tradable instrument.
 *
 * @param exchangeId exchange-assigned numeric product id
 * @param symbol instrument symbol, for example {@code BTCUSD}
 * @param contractType exchange contract type, for example {@code perpetual_futures}
 * @param tickSize minimum price increment
 * @param contractValue underlying quantity represented by one contract
 * @param tradable {@code true} if the instrument is live and accepting orders
 */
public record Instrument(
    long exchangeId,
    String symbol,
    String contractType,
    BigDecimal tickSize,
    BigDecimal contractValue,
    boolean tradable) {

  /** Validates mandatory fields. */
  public Instrument {
    Objects.requireNonNull(symbol, "symbol");
    Objects.requireNonNull(tickSize, "tickSize");
  }
}
