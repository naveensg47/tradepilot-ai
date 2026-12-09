package ai.tradepilot.signal.timeframe;

import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.MarketDataProperties;
import ai.tradepilot.signal.SignalSettings;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Knows which candle size each instrument's signals use (ADR-0025). Choices are 15 minutes, 1 hour
 * and 4 hours; instruments nobody has chosen for use {@code tradepilot.signal.default-timeframes}
 * (BTC 15m), else {@code default-timeframe} (1h).
 *
 * <p>Read at every candle close, so it reads the small table each time instead of caching: a change
 * takes effect at the next close without a restart, and several app instances agree.
 */
@Service
public class SignalTimeframeService {

  /** The candle sizes a trader can choose for signals. */
  public static final List<Timeframe> CHOICES = List.of(Timeframe.M15, Timeframe.H1, Timeframe.H4);

  private static final Logger log = LoggerFactory.getLogger(SignalTimeframeService.class);

  private final SignalTimeframeRepository repository;
  private final MarketDataProperties marketData;
  private final SignalSettings settings;
  private final Clock clock;

  /**
   * @param repository stored choices
   * @param marketData followed instruments and stored candle sizes
   * @param settings signal settings (the default candle size)
   * @param clock time source
   */
  public SignalTimeframeService(
      SignalTimeframeRepository repository,
      MarketDataProperties marketData,
      SignalSettings settings,
      Clock clock) {
    this.repository = repository;
    this.marketData = marketData;
    this.settings = settings;
    this.clock = clock;
  }

  /**
   * Returns the candle size one instrument's signals use now.
   *
   * @param symbol instrument symbol
   * @return the chosen size, or the default
   */
  public Timeframe current(String symbol) {
    SignalTimeframeChoice choice = repository.findAll().get(symbol);
    return choice == null ? settings.defaultTimeframeOf(symbol) : choice.timeframe();
  }

  /**
   * Returns the choice of every followed instrument, in configuration order.
   *
   * @return one entry per instrument; {@link SignalTimeframeChoice#isDefault()} marks defaults
   */
  public List<SignalTimeframeChoice> all() {
    Map<String, SignalTimeframeChoice> stored = repository.findAll();
    return marketData.symbols().stream()
        .map(symbol ->
            stored.getOrDefault(
                symbol,
                new SignalTimeframeChoice(symbol, settings.defaultTimeframeOf(symbol), null)))
        .toList();
  }

  /**
   * Chooses the candle size for one instrument. It applies from the next close of that size; trades
   * already open keep the candle size they started with.
   *
   * @param symbol a followed instrument
   * @param timeframe one of {@link #CHOICES}
   * @param userId who chose it
   * @return the stored choice
   * @throws IllegalArgumentException for an unknown instrument, a size that is not a choice, or a
   *     size whose candles are not stored
   */
  public SignalTimeframeChoice choose(String symbol, Timeframe timeframe, UUID userId) {
    if (!marketData.symbols().contains(symbol)) {
      throw new IllegalArgumentException("Unknown instrument: " + symbol);
    }
    if (!CHOICES.contains(timeframe)) {
      throw new IllegalArgumentException("Signals can use 15m, 1h or 4h candles");
    }
    if (!marketData.stores(timeframe)) {
      throw new IllegalArgumentException(
          timeframe.code() + " candles are not stored; add it to tradepilot.marketdata.timeframes");
    }
    Timeframe before = current(symbol);
    Instant now = clock.instant();
    repository.save(symbol, timeframe, userId, now);
    log.info(
        "Signal candle size for {} changed from {} to {} by user {}",
        symbol,
        before.code(),
        timeframe.code(),
        userId);
    return new SignalTimeframeChoice(symbol, timeframe, now);
  }
}
