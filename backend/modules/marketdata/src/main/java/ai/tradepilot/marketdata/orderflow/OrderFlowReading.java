package ai.tradepilot.marketdata.orderflow;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.Locale;
import java.util.Objects;

/**
 * Who is pushing an instrument right now (ADR-0079): the share of the last few minutes' traded
 * volume where the buyer crossed the spread, and where the seller did.
 *
 * @param symbol instrument
 * @param buyPercent buyers' share of the volume, 0 to 100
 * @param sellPercent sellers' share of the volume, 0 to 100 (adds up to 100 with buyers)
 * @param buyVolume contracts bought by takers
 * @param sellVolume contracts sold by takers
 * @param trades trades counted
 * @param window how far back it counts
 * @param control who is in control
 * @param controlPercent the share at which a side counts as in control
 * @param at when it was worked out
 */
public record OrderFlowReading(
    String symbol,
    int buyPercent,
    int sellPercent,
    BigDecimal buyVolume,
    BigDecimal sellVolume,
    int trades,
    Duration window,
    Control control,
    int controlPercent,
    Instant at) {

  /** Requires the fields. */
  public OrderFlowReading {
    Objects.requireNonNull(symbol, "symbol");
    Objects.requireNonNull(control, "control");
    Objects.requireNonNull(window, "window");
    Objects.requireNonNull(at, "at");
  }

  /**
   * One plain line for the AI's brief and the logs, for example "Buyers 64%, sellers 36% of the
   * last 3 minutes' trading (412 trades): buyers in control".
   *
   * @return the line
   */
  public String describe() {
    String who =
        switch (control) {
          case BUYERS -> "buyers in control";
          case SELLERS -> "sellers in control";
          case BALANCED -> "neither side in control";
          case TOO_QUIET -> "too little trading to call";
        };
    return String.format(
        Locale.ROOT,
        "Buyers %d%%, sellers %d%% of the last %d minutes' trading (%d trades): %s",
        buyPercent,
        sellPercent,
        Math.max(1, window.toMinutes()),
        trades,
        who);
  }

  /** Who is pushing. */
  public enum Control {
    /** Buyers have at least the control share of the volume. */
    BUYERS,
    /** Sellers have at least the control share of the volume. */
    SELLERS,
    /** Neither side has the control share. */
    BALANCED,
    /** Too few trades in the window to call. */
    TOO_QUIET
  }
}
