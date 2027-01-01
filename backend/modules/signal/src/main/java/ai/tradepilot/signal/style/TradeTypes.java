package ai.tradepilot.signal.style;

import ai.tradepilot.analysis.indicator.IndicatorCalculator;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.marketdata.CandleRepository;
import ai.tradepilot.marketdata.MarketDataProperties;
import ai.tradepilot.signal.decision.TradeHorizon;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * The trade types the AI may pick on its own read, each with its own limits (ADR-0114).
 *
 * <p>Before trade types, every own-read plan was checked against the instrument's style, which is
 * Scalp by default: a stop of 0.75 to 2.5 average 5 minute candle ranges. A clean 15 minute or 1
 * hour setup needs its stop beyond a 15 minute or hourly level, which is far wider, so it was
 * rejected and only scalps were traded. Now each type is checked against its own chart: the stop
 * range is the type's ATR multiples times the average candle range of the type's candle size (5
 * minutes for a scalp, 15 for intraday, 1 hour for a swing).
 *
 * <p>Design: a small strategy-per-type lookup (the {@link StyleProfile} of each type, already
 * configured under {@code tradepilot.signal.styles.profiles}) plus the market's candle range for
 * that type now. It is used by the AI's brief (what may I plan?), by the plan check (is the AI's
 * plan inside its type's limits?) and by ready trades when they fire.
 */
@Component
public class TradeTypes {

  private static final Logger log = LoggerFactory.getLogger(TradeTypes.class);

  private final TradeTypeSettings settings;
  private final TradingStyleService styles;
  private final CandleRepository candles;
  private final IndicatorCalculator indicators;
  private final MarketDataProperties marketData;

  /**
   * Creates the lookup.
   *
   * @param settings which types the AI may pick
   * @param styles each type's limits and the instrument's own style
   * @param candles stored candles, for each type's candle range
   * @param indicators the ATR calculation used everywhere else
   * @param marketData which candle sizes are stored
   */
  public TradeTypes(
      TradeTypeSettings settings,
      TradingStyleService styles,
      CandleRepository candles,
      IndicatorCalculator indicators,
      MarketDataProperties marketData) {
    this.settings = settings;
    this.styles = styles;
    this.candles = candles;
    this.indicators = indicators;
    this.marketData = marketData;
  }

  /**
   * One trade type with its limits now.
   *
   * @param style scalp, intraday or swing
   * @param profile the type's stop and target rules
   * @param timeframe the type's candle size
   * @param atr the average candle range of that size now, in price points
   */
  public record Limits(TradingStyle style, StyleProfile profile, Timeframe timeframe, double atr) {

    /**
     * The trade type as stored with a signal.
     *
     * @return the horizon
     */
    public TradeHorizon horizon() {
      return new TradeHorizon(
          style, timeframe, BigDecimal.valueOf(atr).setScale(4, RoundingMode.HALF_UP));
    }
  }

  /**
   * Whether the AI picks the trade type itself.
   *
   * @return {@code true} when trade types are on
   */
  public boolean enabled() {
    return settings.enabled();
  }

  /**
   * The types the AI may plan now, with their limits: every allowed type whose candles are stored
   * and long enough to measure. With trade types off, only the instrument's own style is offered.
   *
   * @param symbol instrument
   * @param at the moment of the read
   * @param readFrame the candle size just read
   * @param readAtr that size's average candle range, reused when a type trades the same size
   * @return the types offered, smallest first; never empty
   */
  public List<Limits> offered(String symbol, Instant at, Timeframe readFrame, double readAtr) {
    Limits own = own(symbol, at, readFrame, readAtr);
    if (!settings.enabled()) {
      return List.of(own);
    }
    List<Limits> offered = new ArrayList<>();
    for (TradingStyle style : settings.allowedOn(symbol)) {
      limitsOf(symbol, style, at, readFrame, readAtr).ifPresent(offered::add);
    }
    return offered.isEmpty() ? List.of(own) : List.copyOf(offered);
  }

  /**
   * The limits for the type the AI chose. No type given, a type not allowed, or one that cannot be
   * measured now falls back to the instrument's own style, or to the smallest type its market takes
   * (ADR-0193).
   *
   * @param symbol instrument
   * @param chosen the AI's type, or {@code null}
   * @param at now
   * @param readFrame the candle size just read
   * @param readAtr that size's average candle range
   * @return the limits to check the plan with
   */
  public Limits forChoice(
      String symbol, TradingStyle chosen, Instant at, Timeframe readFrame, double readAtr) {
    if (settings.enabled() && chosen != null) {
      if (settings.allowedOn(symbol).contains(chosen)) {
        Optional<Limits> limits = limitsOf(symbol, chosen, at, readFrame, readAtr);
        if (limits.isPresent()) {
          return limits.get();
        }
        log.warn(
            "{} {} trade: no {} candle range now; using the instrument's style",
            symbol,
            chosen,
            styles.settings().profile(chosen).candleSize().code());
      } else {
        log.info(
            "{}: the AI picked {}, which is not allowed; using the instrument's style",
            symbol,
            chosen);
      }
    }
    return own(symbol, at, readFrame, readAtr);
  }

  /**
   * Why a code setup may not be traded with code's own stop and targets: they follow the
   * instrument's style, and this market does not take that type (ADR-0193).
   *
   * @param symbol instrument
   * @return the reason, or empty when code's plan may be traded
   */
  public Optional<String> codePlanClosed(String symbol) {
    return settings.closedReason(symbol, styles.styleOf(symbol));
  }

  /**
   * The instrument's own style, or the smallest type its market takes, measured on its own candles
   * when it can be, else on the read's.
   */
  private Limits own(String symbol, Instant at, Timeframe readFrame, double readAtr) {
    TradingStyle style = settings.inPlaceOf(symbol, styles.styleOf(symbol));
    return limitsOf(symbol, style, at, readFrame, readAtr)
        .orElseGet(() -> new Limits(style, styles.settings().profile(style), readFrame, readAtr));
  }

  /** One type's limits now, or empty when its candles are not stored or too few. */
  private Optional<Limits> limitsOf(
      String symbol, TradingStyle style, Instant at, Timeframe readFrame, double readAtr) {
    StyleProfile profile = styles.settings().profile(style);
    Timeframe frame = profile.candleSize();
    if (frame == readFrame && readAtr > 0) {
      return Optional.of(new Limits(style, profile, frame, readAtr));
    }
    if (!marketData.stores(frame)) {
      return Optional.empty();
    }
    return atrOf(symbol, frame, at).map(atr -> new Limits(style, profile, frame, atr));
  }

  /**
   * The ATR 14 of the last closed candles of one size, calculated the same way as for the read.
   *
   * @param symbol instrument
   * @param frame candle size
   * @param at only candles closed by then
   * @return the average range, or empty when too few candles are stored
   */
  private Optional<Double> atrOf(String symbol, Timeframe frame, Instant at) {
    int needed = indicators.settings().minBars();
    List<Candle> history = candles.findLatest(symbol, frame, frame.floor(at), needed);
    if (history.size() < needed) {
      log.debug(
          "{} {}: {} candles stored, {} needed for the ATR",
          symbol,
          frame.code(),
          history.size(),
          needed);
      return Optional.empty();
    }
    double atr = indicators.calculate(history).snapshotAt(history.size() - 1).atr14();
    return atr > 0 ? Optional.of(atr) : Optional.empty();
  }
}
