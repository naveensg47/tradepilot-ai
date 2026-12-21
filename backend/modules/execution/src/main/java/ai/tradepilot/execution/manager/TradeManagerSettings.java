package ai.tradepilot.execution.manager;

import ai.tradepilot.common.domain.Timeframe;
import java.math.BigDecimal;
import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Trade manager settings, bound from {@code tradepilot.trading.manager.*} (ADR-0026).
 *
 * @param enabled run the manager; off leaves trades to their exchange stop and take-profit only
 * @param partialFraction share of the position taken off at target 1 (rounded down; a one-contract
 *     trade only moves its stop)
 * @param breakEvenBufferPct the break-even stop sits this percent beyond the entry, so the fees of
 *     entry and exit are covered
 * @param trailAtrMultiple the trailing stop hangs this many ATRs behind the best price
 * @param minStopGapAtr a moved stop must stay at least this many ATRs from the price, or Delta
 *     would trigger it at once
 * @param timeStopBars close a trade that has not reached target 1 after this many candles; 0 (the
 *     default since ADR-0116) never closes a trade because of time, for every trade type
 * @param maxExitAttempts closing orders tried before the manager gives up and leaves the trade to
 *     its stop on the exchange
 * @param target2Fraction share of the contracts still open taken off at target 2 (rounded down; at
 *     least one contract always stays for target 3) (ADR-0041)
 * @param securedTrailAtrMultiple after target 2 the stop trails this many ATRs behind the best
 *     price, closer than before, and never looser than target 1
 * @param pendingGiveUpAfter an order whose answer was lost and that the exchange still does not
 *     know after this long never reached it
 * @param swingTrail after target 1, hang the stop under each new swing low (above each swing high
 *     on a short) of {@code swingTimeframe} candles instead of a fixed ATR distance (ADR-0073); the
 *     ATR trail is the fallback while no swing has formed
 * @param swingTimeframe candle size whose swings the stop follows, for example {@code 5m}
 * @param swingStrength a swing low is lower than this many candles on each side
 * @param swingBufferAtr the stop sits this many ATRs beyond the swing, so a wick to the exact low
 *     does not take the trade out
 * @param swingLookback newest candles searched for the latest swing
 */
@ConfigurationProperties("tradepilot.trading.manager")
public record TradeManagerSettings(
    @DefaultValue("true") boolean enabled,
    @DefaultValue("0.5") BigDecimal partialFraction,
    @DefaultValue("0.1") BigDecimal breakEvenBufferPct,
    @DefaultValue("2.0") BigDecimal trailAtrMultiple,
    @DefaultValue("0.25") BigDecimal minStopGapAtr,
    @DefaultValue("0") int timeStopBars,
    @DefaultValue("3") int maxExitAttempts,
    @DefaultValue("2m") Duration pendingGiveUpAfter,
    @DefaultValue("0.5") BigDecimal target2Fraction,
    @DefaultValue("1.0") BigDecimal securedTrailAtrMultiple,
    @DefaultValue("true") boolean swingTrail,
    @DefaultValue("5m") String swingTimeframe,
    @DefaultValue("2") int swingStrength,
    @DefaultValue("0.1") BigDecimal swingBufferAtr,
    @DefaultValue("30") int swingLookback) {

  /** Binds the record; checks the swing settings. */
  @ConstructorBinding
  public TradeManagerSettings {
    Timeframe.fromCode(swingTimeframe);
    if (swingStrength < 1 || swingLookback < 2 * swingStrength + 1) {
      throw new IllegalArgumentException(
          "swing-strength must be at least 1 and swing-lookback at least 2 x strength + 1");
    }
  }

  /**
   * The settings before ADR-0073, with the ATR trail only (the backtest replays trades this way).
   *
   * @param enabled run the manager
   * @param partialFraction share taken off at target 1
   * @param breakEvenBufferPct break-even buffer in percent of the entry
   * @param trailAtrMultiple ATRs the stop trails behind the best price
   * @param minStopGapAtr smallest distance of a moved stop from the price, in ATRs
   * @param timeStopBars candles before the time stop
   * @param maxExitAttempts closing orders tried
   * @param pendingGiveUpAfter when a lost order is taken as never sent
   * @param target2Fraction share of the rest taken off at target 2
   * @param securedTrailAtrMultiple ATRs the stop trails after target 2
   */
  public TradeManagerSettings(
      boolean enabled,
      BigDecimal partialFraction,
      BigDecimal breakEvenBufferPct,
      BigDecimal trailAtrMultiple,
      BigDecimal minStopGapAtr,
      int timeStopBars,
      int maxExitAttempts,
      Duration pendingGiveUpAfter,
      BigDecimal target2Fraction,
      BigDecimal securedTrailAtrMultiple) {
    this(
        enabled,
        partialFraction,
        breakEvenBufferPct,
        trailAtrMultiple,
        minStopGapAtr,
        timeStopBars,
        maxExitAttempts,
        pendingGiveUpAfter,
        target2Fraction,
        securedTrailAtrMultiple,
        false,
        "5m",
        2,
        new BigDecimal("0.1"),
        30);
  }

  /**
   * Whether trades are closed when their time limit passes (ADR-0116).
   *
   * @return {@code true} when {@code timeStopBars} is above 0
   */
  public boolean timeStopsOn() {
    return timeStopBars > 0;
  }

  /** The candle size whose swings the stop follows. */
  public Timeframe swingFrame() {
    return Timeframe.fromCode(swingTimeframe);
  }

  /**
   * The defaults, for tests.
   *
   * @return settings as in {@code application.yml}
   */
  public static TradeManagerSettings defaults() {
    return new TradeManagerSettings(
        true,
        new BigDecimal("0.5"),
        new BigDecimal("0.1"),
        new BigDecimal("2.0"),
        new BigDecimal("0.25"),
        0,
        3,
        Duration.ofMinutes(2),
        new BigDecimal("0.5"),
        new BigDecimal("1.0"),
        true,
        "5m",
        2,
        new BigDecimal("0.1"),
        30);
  }
}
