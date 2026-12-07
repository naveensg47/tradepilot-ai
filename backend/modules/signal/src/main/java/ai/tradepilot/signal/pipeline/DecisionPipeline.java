package ai.tradepilot.signal.pipeline;

import ai.tradepilot.analysis.indicator.IndicatorCalculator;
import ai.tradepilot.analysis.indicator.IndicatorSeries;
import ai.tradepilot.analysis.indicator.IndicatorSnapshot;
import ai.tradepilot.analysis.judge.AiCallInfo;
import ai.tradepilot.analysis.judge.JudgeResult;
import ai.tradepilot.analysis.judge.SetupJudge;
import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.judge.SetupRequest;
import ai.tradepilot.analysis.judge.claude.SetupPromptBuilder;
import ai.tradepilot.analysis.regime.MarketRegime;
import ai.tradepilot.analysis.regime.RegimeAssessment;
import ai.tradepilot.analysis.regime.RegimeClassifier;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.DerivativesStats;
import ai.tradepilot.common.domain.Instrument;
import ai.tradepilot.context.MarketContextService;
import ai.tradepilot.marketdata.CandleClosedEvent;
import ai.tradepilot.marketdata.CandleRepository;
import ai.tradepilot.marketdata.ConditionalOnMarketDataEnabled;
import ai.tradepilot.marketdata.InstrumentCatalog;
import ai.tradepilot.signal.SignalSettings;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.DecisionOutcome;
import ai.tradepilot.signal.decision.DecisionRecordedEvent;
import ai.tradepilot.signal.decision.DecisionRepository;
import ai.tradepilot.signal.decision.Evaluation;
import ai.tradepilot.signal.decision.SetupEvaluator;
import ai.tradepilot.signal.decision.SignalCreatedEvent;
import ai.tradepilot.signal.decision.SkipReason;
import ai.tradepilot.signal.decision.TradeSignal;
import java.time.Clock;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.event.EventListener;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/**
 * Runs once per instrument per candle close and records exactly one decision (HLD "Autopilot
 * decision pipeline", Phase 2a part):
 *
 * <ol>
 *   <li>load ~90 days of candles and compute indicators;
 *   <li>label the regime; <b>chaotic means stay out</b>, without an AI call;
 *   <li>fetch funding and open interest;
 *   <li>ask the AI to judge the setup;
 *   <li>apply the code rules: levels, reward-to-risk, size;
 *   <li>store the decision, taken or skipped, and publish events.
 * </ol>
 *
 * <p>Runs asynchronously (virtual threads), so a slow AI call never delays candle polling. A
 * repeated event for the same candle is ignored, so the AI is never asked twice. Active whenever
 * candle ingestion is on; without a Claude key it still records every candle (as {@code
 * AI_UNAVAILABLE} or {@code REGIME_CHAOTIC}).
 */
@Service
@ConditionalOnMarketDataEnabled
public class DecisionPipeline {

  private static final Logger log = LoggerFactory.getLogger(DecisionPipeline.class);
  private static final String CORRELATION_ID = "correlationId";

  private final CandleRepository candles;
  private final IndicatorCalculator indicators;
  private final RegimeClassifier regimes;
  private final MarketContextService context;
  private final SetupJudge judge;
  private final SetupEvaluator evaluator;
  private final InstrumentCatalog instruments;
  private final DecisionRepository decisions;
  private final ApplicationEventPublisher events;
  private final SignalSettings settings;
  private final Clock clock;

  /**
   * @param candles stored candles
   * @param indicators indicator calculator
   * @param regimes regime classifier
   * @param context funding and open interest
   * @param judge AI setup judge
   * @param evaluator code rules
   * @param instruments contract specifications
   * @param decisions decision store
   * @param events event publisher
   * @param settings signal settings
   * @param clock time source
   */
  public DecisionPipeline(
      CandleRepository candles,
      IndicatorCalculator indicators,
      RegimeClassifier regimes,
      MarketContextService context,
      SetupJudge judge,
      SetupEvaluator evaluator,
      InstrumentCatalog instruments,
      DecisionRepository decisions,
      ApplicationEventPublisher events,
      SignalSettings settings,
      Clock clock) {
    this.candles = candles;
    this.indicators = indicators;
    this.regimes = regimes;
    this.context = context;
    this.judge = judge;
    this.evaluator = evaluator;
    this.instruments = instruments;
    this.decisions = decisions;
    this.events = events;
    this.settings = settings;
    this.clock = clock;
  }

  /**
   * Entry point: a candle closed. Runs on its own virtual thread.
   *
   * @param event the closed candle
   */
  @Async
  @EventListener
  public void onCandleClosed(CandleClosedEvent event) {
    MDC.put(CORRELATION_ID, UUID.randomUUID().toString());
    try {
      decide(event.candle());
    } catch (DuplicateKeyException e) {
      log.info(
          "Decision for {} {} already stored by another run",
          event.candle().symbol(),
          event.candle().openTime());
    } catch (RuntimeException e) {
      log.error("Analysis of {} {} failed", event.candle().symbol(), event.candle().openTime(), e);
    } finally {
      MDC.remove(CORRELATION_ID);
    }
  }

  /**
   * Analyses one closed candle and stores the decision.
   *
   * @param closed the closed candle
   * @return the stored decision, or empty when this candle was already decided
   */
  public Optional<Decision> decide(Candle closed) {
    String symbol = closed.symbol();
    if (decisions.exists(symbol, closed.timeframe(), closed.openTime())) {
      log.info("{} {} already decided; ignoring repeated event", symbol, closed.openTime());
      return Optional.empty();
    }
    Draft draft = new Draft(closed);
    List<Candle> history =
        candles.findLatest(symbol, closed.timeframe(), closed.closeTime(), settings.lookbackBars());
    if (history.size() < indicators.settings().minBars()) {
      return Optional.of(
          record(
              draft.skip(
                  SkipReason.INSUFFICIENT_HISTORY,
                  "%d candles stored, %d needed"
                      .formatted(history.size(), indicators.settings().minBars()))));
    }

    IndicatorSeries series = indicators.calculate(history);
    draft.indicators = series.snapshotAt(series.lastIndex());
    RegimeAssessment regime = regimes.classify(series);
    draft.regime = regime;
    log.info("{} regime {}: {}", symbol, regime.regime(), regime.reason());
    if (regime.regime() == MarketRegime.CHAOTIC) {
      return Optional.of(
          record(draft.skip(SkipReason.REGIME_CHAOTIC, "Regime chaotic: " + regime.reason())));
    }

    draft.derivatives = context.derivatives(symbol).orElse(null);
    List<Candle> recent =
        history.subList(Math.max(0, history.size() - settings.recentCandles()), history.size());
    SetupRequest request =
        new SetupRequest(
            symbol,
            closed.timeframe(),
            closed.openTime(),
            regime,
            draft.indicators,
            draft.derivatives,
            recent);

    JudgeResult result = judge.judge(request);
    draft.promptVersion = SetupPromptBuilder.PROMPT_VERSION;
    return Optional.of(record(evaluate(draft, result)));
  }

  /** Turns the AI result into a decision draft through the code rules. */
  private Decision evaluate(Draft draft, JudgeResult result) {
    return switch (result) {
      case JudgeResult.Unavailable u -> {
        draft.aiCall = u.call();
        yield draft.skip(SkipReason.AI_UNAVAILABLE, u.code() + ": " + u.detail());
      }
      case JudgeResult.Judged j -> {
        draft.aiCall = j.call();
        draft.judgement = j.judgement();
        Instrument instrument;
        try {
          instrument = instruments.get(draft.closed.symbol());
        } catch (RuntimeException e) {
          log.warn("Instrument {} unavailable: {}", draft.closed.symbol(), e.getMessage());
          yield draft.skip(SkipReason.INSTRUMENT_UNAVAILABLE, e.getMessage());
        }
        Evaluation evaluation =
            evaluator.evaluate(
                j.judgement(),
                draft.regime.regime(),
                draft.indicators,
                draft.closed.close(),
                instrument);
        yield switch (evaluation) {
          case Evaluation.Accepted a -> draft.signal(a.signal());
          case Evaluation.Rejected r -> draft.skip(r.reason(), r.detail());
        };
      }
    };
  }

  /** Stores the decision, logs it and publishes the events. */
  private Decision record(Decision decision) {
    Decision stored = decisions.save(decision);
    if (stored.outcome() == DecisionOutcome.SIGNAL) {
      TradeSignal s = stored.signal();
      log.info(
          "SIGNAL #{} {} {} {} conviction {}: entry {} stop {} targets {}/{}/{} R:R {} size {}",
          stored.id(),
          stored.symbol(),
          s.direction(),
          s.setupType(),
          s.conviction(),
          s.levels().entry(),
          s.levels().stop(),
          s.levels().target1(),
          s.levels().target2(),
          s.levels().target3(),
          s.levels().rewardToRisk(),
          s.size().contracts());
      events.publishEvent(new SignalCreatedEvent(stored));
    } else {
      log.info(
          "SKIPPED #{} {} {}: {} ({})",
          stored.id(),
          stored.symbol(),
          stored.candleOpenTime(),
          stored.skipReason(),
          stored.skipDetail());
    }
    events.publishEvent(new DecisionRecordedEvent(stored));
    return stored;
  }

  /** Collects facts as the pipeline goes, then becomes a {@link Decision} (Builder pattern). */
  private final class Draft {
    private final Candle closed;
    private RegimeAssessment regime;
    private IndicatorSnapshot indicators;
    private DerivativesStats derivatives;
    private SetupJudgement judgement;
    private AiCallInfo aiCall;
    private String promptVersion;

    /** Starts a draft for one closed candle. */
    private Draft(Candle closed) {
      this.closed = closed;
    }

    /** Builds a skipped decision. */
    private Decision skip(SkipReason reason, String detail) {
      return build(DecisionOutcome.SKIPPED, reason, detail, null);
    }

    /** Builds a signal decision. */
    private Decision signal(TradeSignal signal) {
      return build(DecisionOutcome.SIGNAL, null, null, signal);
    }

    /** Assembles the record. */
    private Decision build(
        DecisionOutcome outcome, SkipReason reason, String detail, TradeSignal signal) {
      return new Decision(
          null,
          closed.symbol(),
          closed.timeframe(),
          closed.openTime(),
          clock.instant(),
          closed.close(),
          regime == null ? null : regime.regime(),
          regime == null ? null : regime.reason(),
          indicators,
          derivatives,
          outcome,
          reason,
          detail,
          judgement,
          aiCall,
          promptVersion,
          signal);
    }
  }
}
