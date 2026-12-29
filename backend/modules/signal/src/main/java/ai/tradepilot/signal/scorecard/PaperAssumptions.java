package ai.tradepilot.signal.scorecard;

import java.util.List;

/**
 * The simulation assumptions behind every paper result (R09): how the signal tracker turns a plan
 * into a result without an exchange. They are stated here once, versioned, and sent with the
 * scorecard, so a paper number is never read as if it were an exchange fill.
 */
public final class PaperAssumptions {

  /** Bumped whenever a rule below changes, so old and new paper results are not mixed silently. */
  public static final String VERSION = "paper-v2";

  /** The rules, in plain words, in the order a trade meets them. */
  public static final List<String> RULES =
      List.of(
          "Prices are the real market's, also while trading on the testnet. Time the app was off is"
              + " filled in from 1-minute candles.",
          "The entry fills in full as soon as the price touches the planned entry (no queue, no"
              + " partial fill).",
          "The stop and the targets fill exactly at their prices (no slippage).",
          "Inside one candle the stop is assumed to come before the target.",
          "No trading fees or funding are taken off paper results.",
          "Results are kept in R to 6 decimals; points are R times the planned risk, money is R"
              + " times the reference balance times the allowed risk %.");

  /** Not instantiable: constants only. */
  private PaperAssumptions() {}
}
