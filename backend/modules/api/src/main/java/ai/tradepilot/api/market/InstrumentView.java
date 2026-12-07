package ai.tradepilot.api.market;

import ai.tradepilot.common.domain.Instrument;

/**
 * JSON shape of an instrument's contract specification. The UI uses the tick size to format prices
 * with exactly as many decimals as the exchange quotes.
 *
 * @param symbol instrument symbol
 * @param contractType exchange contract type
 * @param tickSize minimum price step, as a decimal string
 * @param contractValue underlying quantity of one contract, as a decimal string
 * @param tradable {@code true} if the exchange accepts orders
 */
public record InstrumentView(
    String symbol, String contractType, String tickSize, String contractValue, boolean tradable) {

  /** Converts an instrument. */
  public static InstrumentView from(Instrument i) {
    return new InstrumentView(
        i.symbol(),
        i.contractType(),
        Decimals.text(i.tickSize()),
        Decimals.text(i.contractValue()),
        i.tradable());
  }
}
