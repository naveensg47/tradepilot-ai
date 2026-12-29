package ai.tradepilot.backtest.aitest;

import ai.tradepilot.backtest.research.history.HistoryBackfill;
import ai.tradepilot.backtest.research.history.ResearchCandleRepository;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.context.macro.MacroHistory;
import ai.tradepilot.context.macro.MacroSettings;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.function.Consumer;
import org.springframework.stereotype.Component;

/**
 * Loads the {@link PastInputs} of a market (ADR-0141). Funding and open interest come from the
 * exchange and are stored like candles; the other markets are read again for each test.
 */
@Component
class PastInputsLoader {

  private static final String FUNDING = "FUNDING:";
  private static final String OPEN_INTEREST = "OI:";

  private final HistoryBackfill backfill;
  private final ResearchCandleRepository candles;
  private final MacroHistory macro;
  private final MacroSettings macroSettings;
  private final Clock clock;

  /**
   * @param backfill fills gaps in the stored history
   * @param candles stored history
   * @param macro past prices of the other markets
   * @param macroSettings which markets' live reads get them
   * @param clock time source
   */
  PastInputsLoader(
      HistoryBackfill backfill,
      ResearchCandleRepository candles,
      MacroHistory macro,
      MacroSettings macroSettings,
      Clock clock) {
    this.backfill = backfill;
    this.candles = candles;
    this.macro = macro;
    this.macroSettings = macroSettings;
    this.clock = clock;
  }

  /**
   * Loads everything from the first moment a test may use.
   *
   * @param market the market
   * @param firstMoment the first moment
   * @param progress progress lines
   * @return the inputs
   */
  PastInputs load(PastMarket market, Instant firstMoment, Consumer<String> progress) {
    String symbol = market.symbol();
    progress.accept("Loading funding, the dollar, yields and crude for " + symbol);
    boolean told = macroSettings.enabled() && macroSettings.appliesTo().contains(symbol);
    return new PastInputs(
        market.instrument(),
        hours(FUNDING + symbol, firstMoment, progress),
        hours(OPEN_INTEREST + symbol, firstMoment, progress),
        told ? macro.load(firstMoment, clock.instant()) : null);
  }

  /** Hourly values from two days before the first moment, for the change over six hours. */
  private List<Candle> hours(String symbol, Instant firstMoment, Consumer<String> progress) {
    Instant now = clock.instant();
    int days = (int) Duration.between(firstMoment, now).toDays() + 2;
    backfill.ensure(symbol, Timeframe.H1, days, 0, progress);
    return candles.findRange(symbol, Timeframe.H1, now.minus(Duration.ofDays(days)), now);
  }
}
