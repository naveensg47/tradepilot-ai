package ai.tradepilot.backtest.research.search;

import ai.tradepilot.analysis.setup.Bars;
import ai.tradepilot.backtest.BacktestSettings;
import ai.tradepilot.backtest.research.engine.CostModel;
import ai.tradepilot.backtest.research.engine.FundingRates;
import ai.tradepilot.backtest.research.engine.TradingRules;
import ai.tradepilot.backtest.research.history.HistoryBackfill;
import ai.tradepilot.backtest.research.history.HistoryCoverage;
import ai.tradepilot.backtest.research.history.ResearchCandleRepository;
import ai.tradepilot.backtest.research.regime.RegimeLabeller;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Instrument;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.InstrumentCatalog;
import ai.tradepilot.risk.discipline.DisciplineProperties;
import ai.tradepilot.risk.discipline.DisciplineSettings;
import ai.tradepilot.risk.discipline.DisciplineSettingsService;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Builds what a research replay needs, the same way for a strategy search and for the daily health
 * check of adopted strategies (ADR-0067): real-market candles with regime labels, the instrument's
 * full costs (fees, spread, slippage, target fill rule and real funding) and the account's
 * discipline limits.
 */
@Component
public class ResearchInputs {

  private static final Logger log = LoggerFactory.getLogger(ResearchInputs.class);

  /** Symbol prefix of an instrument's funding-rate history in the research history. */
  static final String FUNDING_PREFIX = "FUNDING:";

  private final ResearchCandleRepository candles;
  private final HistoryBackfill backfill;
  private final InstrumentCatalog instruments;
  private final DisciplineSettingsService discipline;
  private final DisciplineProperties disciplineProperties;
  private final BacktestSettings fees;
  private final ResearchSettings settings;
  private final RegimeLabeller regimes;
  private final Clock clock;

  /**
   * @param candles research candles
   * @param backfill research history loader
   * @param instruments tick sizes
   * @param discipline the account's discipline limits
   * @param disciplineProperties daily reset zone
   * @param fees fee, tax and slippage settings shared with backtests
   * @param settings research settings, with per-instrument costs
   * @param regimes labels each candle with the live regime classifier
   * @param clock time source
   */
  public ResearchInputs(
      ResearchCandleRepository candles,
      HistoryBackfill backfill,
      InstrumentCatalog instruments,
      DisciplineSettingsService discipline,
      DisciplineProperties disciplineProperties,
      BacktestSettings fees,
      ResearchSettings settings,
      RegimeLabeller regimes,
      Clock clock) {
    this.candles = candles;
    this.backfill = backfill;
    this.instruments = instruments;
    this.discipline = discipline;
    this.disciplineProperties = disciplineProperties;
    this.fees = fees;
    this.settings = settings;
    this.regimes = regimes;
    this.clock = clock;
  }

  /**
   * Candles with their regime labels.
   *
   * @param bars the candles
   * @param labels one regime code per candle
   */
  public record Labelled(Bars bars, byte[] labels) {}

  /**
   * Tops up the stored history: {@code days} back plus the indicator warm-up, up to now.
   *
   * @param symbol instrument
   * @param tf candle size
   * @param days days wanted
   * @param progress progress lines
   * @return what is stored
   */
  public HistoryCoverage ensureHistory(
      String symbol, Timeframe tf, int days, Consumer<String> progress) {
    return backfill.ensure(symbol, tf, days, StrategySearch.WARM_UP, progress);
  }

  /**
   * The stored candles of the last {@code days} plus the warm-up, labelled with the live regime
   * classifier.
   *
   * @param symbol instrument
   * @param tf candle size
   * @param days days wanted
   * @param progress progress lines
   * @return candles and labels
   */
  public Labelled labelled(String symbol, Timeframe tf, int days, Consumer<String> progress) {
    Instant now = clock.instant();
    Instant from =
        now.minus(days, ChronoUnit.DAYS).minus(tf.duration().multipliedBy(StrategySearch.WARM_UP));
    List<Candle> history = candles.findRange(symbol, tf, from, now);
    progress.accept("Labelling " + symbol + " " + tf.code() + " markets");
    return new Labelled(Bars.of(symbol, tf, history), regimes.label(tf, history));
  }

  /**
   * The account's discipline limits.
   *
   * @param userId owner
   * @return limits
   */
  public DisciplineSettings limits(UUID userId) {
    return discipline.view(userId).settings();
  }

  /**
   * The instrument's costs (ADR-0067): its own fee rates where configured (else the backtest's),
   * tax, slippage, spread, fast-market stop slippage, the target fill rule and funding.
   *
   * @param symbol instrument
   * @param days days of funding history wanted
   * @param progress progress lines
   * @return costs
   */
  public CostModel costs(String symbol, int days, Consumer<String> progress) {
    return costs(instruments.get(symbol), funding(symbol, days, progress));
  }

  /**
   * The costs of one instrument with the given funding.
   *
   * @param instrument the instrument, for its tick size
   * @param funding its funding
   * @return costs
   */
  CostModel costs(Instrument instrument, FundingRates funding) {
    ResearchSettings.SymbolCosts c = settings.costsFor(instrument.symbol());
    double tick = instrument.tickSize().doubleValue();
    return new CostModel(
        fraction(c.makerFeePct() != null ? c.makerFeePct() : fees.makerFeePct()),
        fraction(c.takerFeePct() != null ? c.takerFeePct() : fees.takerFeePct()),
        fraction(fees.feeTaxPct()),
        tick * fees.slippageTicks(),
        c.spreadPoints().doubleValue(),
        c.stopSlipAtr(),
        tick * c.targetThroughTicks(),
        funding);
  }

  /**
   * The instrument's real funding history from the exchange, stored like candles under {@code
   * FUNDING:<symbol>}; when it cannot be loaded, a flat fallback rate charged to both sides.
   *
   * @param symbol instrument
   * @param days days of history wanted
   * @param progress progress lines
   * @return funding
   */
  FundingRates funding(String symbol, int days, Consumer<String> progress) {
    ResearchSettings.SymbolCosts c = settings.costsFor(symbol);
    long interval = c.fundingHours() * 3600L;
    double fallback = fraction(c.fundingFallbackPct());
    String fundingSymbol = FUNDING_PREFIX + symbol;
    try {
      backfill.ensure(fundingSymbol, Timeframe.H1, days, 0, progress);
      Instant now = clock.instant();
      List<Candle> rows =
          candles.findRange(fundingSymbol, Timeframe.H1, now.minus(days + 1, ChronoUnit.DAYS), now);
      long[] times = new long[rows.size()];
      double[] rates = new double[rows.size()];
      for (int i = 0; i < rows.size(); i++) {
        times[i] = rows.get(i).openTime().getEpochSecond();
        rates[i] = rows.get(i).close().doubleValue() / 100;
      }
      log.info("Funding history {}: {} hourly rate(s)", symbol, rows.size());
      return new FundingRates(times, rates, fallback, interval);
    } catch (RuntimeException e) {
      log.warn(
          "Funding history for {} unavailable ({}); charging a flat {}% per settlement",
          symbol, e.getMessage(), c.fundingFallbackPct());
      return FundingRates.flat(fallback, interval);
    }
  }

  /**
   * The account's limits as a replay needs them.
   *
   * @param symbol instrument
   * @param limits the account's discipline settings
   * @return trading rules
   */
  public TradingRules rules(String symbol, DisciplineSettings limits) {
    double dailyLossR =
        limits.dailyLossPct().divide(limits.riskPct(), 4, RoundingMode.HALF_UP).doubleValue();
    return new TradingRules(
        limits.maxTradesPerDay(),
        dailyLossR,
        limits.lossStreak(),
        limits.cooldownMinutes() * 60L,
        disciplineProperties.resetZone(),
        settings.weekendClosedSymbols().contains(symbol));
  }

  /** A percentage as a fraction. */
  private static double fraction(BigDecimal pct) {
    return pct.doubleValue() / 100;
  }
}
