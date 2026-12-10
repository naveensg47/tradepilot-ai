package ai.tradepilot.signal.style;

import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.strategy.AdoptedStrategies;
import ai.tradepilot.common.strategy.StrategyInForce;
import ai.tradepilot.marketdata.MarketDataProperties;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Knows how each instrument is traded (ADR-0029): Scalp, Intraday or Swing, and so which candle
 * size its signals use. Instruments nobody has chosen for use {@code
 * tradepilot.signal.styles.defaults}, else {@code default-style}.
 *
 * <p>A strategy or regime playbook adopted from the strategy lab for the instrument's style
 * (ADR-0031, ADR-0032) replaces the style's candle size with its own, so the pipeline runs on the
 * candles the strategy was tested on.
 *
 * <p>Read at every candle close, so it reads the small table each time instead of caching: a change
 * takes effect at the next close without a restart, and several app instances agree.
 */
@Service
public class TradingStyleService {

  private static final Logger log = LoggerFactory.getLogger(TradingStyleService.class);

  private final TradingStyleRepository repository;
  private final MarketDataProperties marketData;
  private final TradingStyleSettings settings;
  private final AdoptedStrategies adopted;
  private final Clock clock;

  /**
   * @param repository stored choices
   * @param marketData followed instruments and stored candle sizes
   * @param settings style presets and defaults
   * @param adopted strategies adopted from the strategy lab
   * @param clock time source
   */
  public TradingStyleService(
      TradingStyleRepository repository,
      MarketDataProperties marketData,
      TradingStyleSettings settings,
      AdoptedStrategies adopted,
      Clock clock) {
    this.repository = repository;
    this.marketData = marketData;
    this.settings = settings;
    this.adopted = adopted;
    this.clock = clock;
  }

  /**
   * Returns the style one instrument is traded with now.
   *
   * @param symbol instrument symbol
   * @return the chosen style, or the default
   */
  public TradingStyle styleOf(String symbol) {
    StyleChoice choice = repository.findAll().get(symbol);
    return choice == null ? settings.defaultOf(symbol) : choice.style();
  }

  /**
   * Returns the rules of the style one instrument is traded with now.
   *
   * @param symbol instrument symbol
   * @return the profile
   */
  public StyleProfile profileOf(String symbol) {
    return settings.profile(styleOf(symbol));
  }

  /**
   * Returns the strategy, or regime playbook (ADR-0032), adopted for one instrument's current
   * style, if the live pipeline can use it. One whose candle size is not stored is ignored (with a
   * warning), so the style's own rules keep trading.
   *
   * @param symbol instrument symbol
   * @return the adopted strategy or playbook, or empty when the style's own rules apply
   */
  public Optional<StrategyInForce> adoptedFor(String symbol) {
    TradingStyle style = styleOf(symbol);
    Optional<StrategyInForce> strategy = adopted.forSignals(symbol, style);
    if (strategy.isPresent() && !marketData.stores(strategy.get().timeframe())) {
      log.warn(
          "Adopted {} {} for {} {} needs {} candles, which are not stored; using the style's own"
              + " rules",
          strategy.get().isPlaybook() ? "playbook" : "strategy",
          strategy.get().parts().getFirst().id(),
          symbol,
          style,
          strategy.get().timeframe().code());
      return Optional.empty();
    }
    return strategy;
  }

  /**
   * Returns the candle size one instrument's signals use now: the adopted strategy's or playbook's,
   * else the style's.
   *
   * @param symbol instrument symbol
   * @return the candle size
   */
  public Timeframe current(String symbol) {
    return adoptedFor(symbol)
        .map(StrategyInForce::timeframe)
        .orElseGet(() -> profileOf(symbol).candleSize());
  }

  /**
   * Returns the presets.
   *
   * @return style settings
   */
  public TradingStyleSettings settings() {
    return settings;
  }

  /**
   * Returns the choice of every followed instrument, in configuration order.
   *
   * @return one entry per instrument; {@link StyleChoice#isDefault()} marks defaults
   */
  public List<StyleChoice> all() {
    Map<String, StyleChoice> stored = repository.findAll();
    return marketData.symbols().stream()
        .map(symbol ->
            stored.getOrDefault(symbol, new StyleChoice(symbol, settings.defaultOf(symbol), null)))
        .toList();
  }

  /**
   * Chooses the style of one instrument. It applies from the next close of the style's candle size;
   * trades already open keep being managed as they started.
   *
   * @param symbol a followed instrument
   * @param style the style
   * @param userId who chose it
   * @return the stored choice
   * @throws IllegalArgumentException for an unknown instrument, or a style whose candles are not
   *     stored
   */
  public StyleChoice choose(String symbol, TradingStyle style, UUID userId) {
    if (!marketData.symbols().contains(symbol)) {
      throw new IllegalArgumentException("Unknown instrument: " + symbol);
    }
    Timeframe size = settings.profile(style).candleSize();
    if (!marketData.stores(size)) {
      throw new IllegalArgumentException(
          size.code() + " candles are not stored; add it to tradepilot.marketdata.timeframes");
    }
    TradingStyle before = styleOf(symbol);
    Instant now = clock.instant();
    repository.save(symbol, style, userId, now);
    log.info(
        "Trading style for {} changed from {} to {} by user {}", symbol, before, style, userId);
    return new StyleChoice(symbol, style, now);
  }
}
