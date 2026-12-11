package ai.tradepilot.backtest.engine;

import ai.tradepilot.analysis.indicator.IndicatorCalculator;
import ai.tradepilot.analysis.indicator.IndicatorSeries;
import ai.tradepilot.analysis.indicator.IndicatorSnapshot;
import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.analysis.priceaction.PriceActionReader;
import ai.tradepilot.analysis.regime.MarketRegime;
import ai.tradepilot.analysis.regime.RegimeAssessment;
import ai.tradepilot.analysis.regime.RegimeClassifier;
import ai.tradepilot.backtest.BacktestSource;
import ai.tradepilot.backtest.strategy.StrategyConfig;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.execution.manager.StopRules;
import ai.tradepilot.execution.manager.TradeManagerSettings;
import ai.tradepilot.risk.discipline.DisciplineRules;
import ai.tradepilot.risk.discipline.DisciplineSettings;
import ai.tradepilot.risk.discipline.TradeLedger.ClosedTrade;
import ai.tradepilot.risk.sizing.PositionSize;
import ai.tradepilot.risk.sizing.PositionSizer;
import ai.tradepilot.signal.candidate.DetectedSetup;
import ai.tradepilot.signal.candidate.SetupDetector;
import ai.tradepilot.signal.decision.Evaluation;
import ai.tradepilot.signal.decision.SetupEvaluator;
import ai.tradepilot.signal.levels.LevelCalculator;
import ai.tradepilot.signal.levels.TradeLevels;
import ai.tradepilot.signal.priceaction.PriceActionSettings;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Replays stored candles through the autopilot's own rules (ADR-0027).
 *
 * <p>At every signal candle close: a trade idea (from the live price action reader, ADR-0035, then
 * the live code setup detector, ADR-0029, or the AI's recorded signal) goes through the discipline
 * limits ({@link DisciplineRules}), then the signal rules ({@link SetupEvaluator}: counter-trend,
 * reward-to-risk) and is sized on the simulated balance. The entry is a limit order at the close
 * that waits one candle, as the bracket order does. An open trade is managed on the finest stored
 * candles with the trade manager's rules ({@link StopRules}): half off at target 1 and the stop to
 * break-even, a trailing stop at candle closes, a time stop, and an early exit when the idea turns
 * the other way.
 *
 * <p>Candles do not say in which order their high and low came, so the replay is pessimistic: when
 * one candle touches both the stop and a target, the stop wins, and a stop moved during a candle
 * only counts from the next one. Stops and market exits pay the taker fee and slippage; the entry
 * pays the maker fee. One trade at a time per run.
 */
@Component
public class BacktestEngine {

  private static final Logger log = LoggerFactory.getLogger(BacktestEngine.class);

  private final IndicatorCalculator indicators;
  private final RegimeClassifier regimes;
  private final PositionSizer sizer;
  private final SetupDetector detector;
  private final PriceActionReader priceAction;
  private final int priceActionCandles;

  /**
   * Without price action: indicator setups only, as before ADR-0035.
   *
   * @param indicators indicator calculator
   * @param regimes regime classifier
   * @param sizer position sizer
   * @param detector the live code setup detector
   */
  public BacktestEngine(
      IndicatorCalculator indicators,
      RegimeClassifier regimes,
      PositionSizer sizer,
      SetupDetector detector) {
    this(indicators, regimes, sizer, detector, null, 0);
  }

  /**
   * The constructor Spring uses: price action setups first, as in the live pipeline (ADR-0035).
   *
   * @param indicators indicator calculator
   * @param regimes regime classifier
   * @param sizer position sizer
   * @param detector the live code setup detector
   * @param priceAction the live price action reader
   * @param settings price action settings (candles per read)
   */
  @Autowired
  public BacktestEngine(
      IndicatorCalculator indicators,
      RegimeClassifier regimes,
      PositionSizer sizer,
      SetupDetector detector,
      PriceActionReader priceAction,
      PriceActionSettings settings) {
    this(
        indicators,
        regimes,
        sizer,
        detector,
        settings.enabled() ? priceAction : null,
        settings.candles());
  }

  /** Assigns the collaborators; {@code priceAction} may be {@code null}. */
  private BacktestEngine(
      IndicatorCalculator indicators,
      RegimeClassifier regimes,
      PositionSizer sizer,
      SetupDetector detector,
      PriceActionReader priceAction,
      int priceActionCandles) {
    this.indicators = indicators;
    this.regimes = regimes;
    this.sizer = sizer;
    this.detector = detector;
    this.priceAction = priceAction;
    this.priceActionCandles = priceActionCandles;
  }

  /**
   * A replay with price action setups, for tests.
   *
   * @param indicators indicator calculator
   * @param regimes regime classifier
   * @param sizer position sizer
   * @param detector the live code setup detector
   * @param priceAction the price action reader
   * @param candles candles per read
   * @return the engine
   */
  static BacktestEngine withPriceAction(
      IndicatorCalculator indicators,
      RegimeClassifier regimes,
      PositionSizer sizer,
      SetupDetector detector,
      PriceActionReader priceAction,
      int candles) {
    return new BacktestEngine(indicators, regimes, sizer, detector, priceAction, candles);
  }

  /**
   * Runs one replay.
   *
   * @param in the candles, rules and starting balance
   * @return trades, balance curve and metrics
   * @throws IllegalArgumentException when there are fewer signal candles than the indicators need
   */
  public BacktestResult run(BacktestInput in) {
    long started = System.nanoTime();
    IndicatorSeries series = indicators.calculate(in.signalCandles());
    List<RegimeAssessment> labels = regimes.classifyEach(series);
    Run run = new Run(in);
    Duration size = in.timeframe().duration();
    List<Candle> replay = in.replayCandles();
    int r = 0;

    for (int i = indicators.settings().minBars() - 1; i <= series.lastIndex(); i++) {
      Candle candle = in.signalCandles().get(i);
      Instant close = candle.openTime().plus(size);
      if (close.isBefore(in.from())) {
        continue;
      }
      if (close.isAfter(in.to())) {
        break;
      }
      while (r < replay.size() && !closeOf(replay.get(r)).isAfter(close)) {
        Candle fine = replay.get(r++);
        if (!fine.openTime().isBefore(in.from())) {
          run.onReplayCandle(fine);
        }
      }
      RegimeAssessment label = labels.get(i);
      IndicatorSnapshot snapshot = series.snapshotAt(i);
      DetectedSetup idea = idea(in, i, candle, label, snapshot, series.snapshotAt(i - 1));
      run.onSignalClose(candle, snapshot, label, idea, close);
    }
    run.finish();
    BacktestResult result = run.result();
    log.info(
        "Backtest {} {} {} {}..{}: {} idea(s), {} trade(s), net {} in {} ms",
        in.instrument().symbol(),
        in.timeframe().code(),
        in.source(),
        in.from(),
        in.to(),
        result.ideas(),
        result.metrics().trades(),
        result.metrics().netPnl().toPlainString(),
        (System.nanoTime() - started) / 1_000_000);
    return result;
  }

  /** The trade idea at one candle close, or {@code null}. */
  private DetectedSetup idea(
      BacktestInput in,
      int index,
      Candle candle,
      RegimeAssessment label,
      IndicatorSnapshot snapshot,
      IndicatorSnapshot previous) {
    if (in.source() == BacktestSource.RECORDED_AI) {
      Direction recorded = in.recorded().get(candle.openTime());
      return recorded == null
          ? null
          : new DetectedSetup(recorded, SetupType.TREND_PULLBACK, "Recorded AI signal");
    }
    if (priceAction != null) {
      List<Candle> window =
          in.signalCandles().subList(Math.max(0, index + 1 - priceActionCandles), index + 1);
      var setup = priceAction.read(window).setup();
      if (setup.isPresent()) {
        return DetectedSetup.of(setup.get());
      }
    }
    if (label == null) {
      return null;
    }
    return detector.detect(label.regime(), candle, snapshot, previous).orElse(null);
  }

  /** Close time of a candle. */
  private static Instant closeOf(Candle c) {
    return c.openTime().plus(c.timeframe().duration());
  }

  /** An entry order waiting to fill. */
  private record PendingEntry(
      Direction direction,
      TradeLevels levels,
      PositionSize size,
      BigDecimal riskPct,
      BigDecimal atr,
      Instant signalAt,
      Instant expiresAt) {}

  /** The open trade; mutable, it lives only inside one run. */
  private static final class Position {
    final PendingEntry plan;
    final Instant openedAt;
    final Instant timeStopAt;
    long open;
    BigDecimal stop;
    BigDecimal best;
    boolean breakEven;
    boolean trailing;
    Instant target1At;
    BigDecimal fees;
    BigDecimal gross = BigDecimal.ZERO;
    BigDecimal exitValue = BigDecimal.ZERO;

    /** Opens the position at the entry price. */
    Position(PendingEntry plan, Instant openedAt, Duration timeStop, BigDecimal entryFee) {
      this.plan = plan;
      this.openedAt = openedAt;
      this.timeStopAt = openedAt.plus(timeStop);
      this.open = plan.size().contracts();
      this.stop = plan.levels().stop();
      this.best = plan.levels().entry();
      this.fees = entryFee;
    }

    Direction dir() {
      return plan.direction();
    }

    /** The reason a stop hit now would be recorded with. */
    BacktestExitReason stopReason() {
      if (trailing) {
        return BacktestExitReason.TRAILING_STOP;
      }
      return breakEven ? BacktestExitReason.BREAK_EVEN : BacktestExitReason.STOP_LOSS;
    }
  }

  /** The state of one replay. */
  private final class Run {
    private final BacktestInput in;
    private final StrategyConfig strategy;
    private final DisciplineSettings discipline;
    private final TradeManagerSettings manager;
    private final SetupEvaluator evaluator;
    private final BigDecimal tick;
    private final BigDecimal contractValue;
    private final Duration size;

    private final List<BacktestTrade> trades = new ArrayList<>();
    private final List<EquityPoint> curve = new ArrayList<>();
    private final LinkedList<ClosedTrade> closedNewestFirst = new LinkedList<>();
    private final Map<String, Integer> skipped = new HashMap<>();
    private int ideas;
    private int notFilled;

    private BigDecimal equity;
    private LocalDate day;
    private BigDecimal dayStartEquity;
    private BigDecimal pnlToday = BigDecimal.ZERO;
    private int entriesToday;

    private PendingEntry pending;
    private Position position;
    private Instant lastTime;
    private BigDecimal lastPrice;

    /** Prepares the rules and the opening balance. */
    Run(BacktestInput in) {
      this.in = in;
      this.strategy = in.strategy();
      this.discipline = strategy.disciplineSettings();
      this.manager = strategy.managerSettings();
      var signal = strategy.signalSettings(in.startingEquity());
      this.evaluator = new SetupEvaluator(signal, new LevelCalculator(signal), sizer);
      this.tick = in.instrument().tickSize();
      this.contractValue =
          in.instrument().contractValue() == null
              ? BigDecimal.ONE
              : in.instrument().contractValue();
      this.size = in.timeframe().duration();
      this.equity = in.startingEquity();
      this.dayStartEquity = equity;
      curve.add(new EquityPoint(in.from(), equity));
    }

    /** One fine candle: fill a waiting entry, or manage the open trade. */
    void onReplayCandle(Candle c) {
      lastTime = closeOf(c);
      lastPrice = c.close();
      if (pending != null && position == null) {
        if (!c.openTime().isBefore(pending.expiresAt())) {
          expire();
        } else if (touches(c, pending.levels().entry())) {
          fill(c);
          // Pessimistic: a stop inside the fill candle counts, a target does not.
          if (stopTouched(c)) {
            exitAll(stopFill(c), position.stopReason(), closeOf(c));
          }
        }
        return;
      }
      if (position != null) {
        manage(c);
      }
    }

    /** One signal candle close: trail, early exit, expiry, then maybe a new entry. */
    void onSignalClose(
        Candle c,
        IndicatorSnapshot snapshot,
        RegimeAssessment label,
        DetectedSetup idea,
        Instant now) {
      lastTime = now;
      lastPrice = c.close();
      if (position != null) {
        if (idea != null && idea.direction() != position.dir()) {
          exitAll(marketFill(position.dir(), c.close()), BacktestExitReason.EARLY_EXIT, now);
        } else if (position.target1At != null) {
          atCandleClose(c);
        }
      }
      if (pending != null && !now.isBefore(pending.expiresAt())) {
        expire();
      }
      if (idea != null && position == null && pending == null) {
        ideas++;
        consider(c, snapshot, label, idea, now);
      }
    }

    /** Closes whatever is still open at the last price. */
    void finish() {
      if (pending != null) {
        expire();
      }
      if (position != null && lastPrice != null) {
        exitAll(marketFill(position.dir(), lastPrice), BacktestExitReason.END_OF_TEST, lastTime);
      }
    }

    /** The result so far. */
    BacktestResult result() {
      return new BacktestResult(
          BacktestMetrics.of(trades, in.startingEquity(), curve),
          trades,
          curve,
          ideas,
          skipped,
          notFilled);
    }

    // ---- Entry ----------------------------------------------------------------------------

    /** Applies the discipline limits and the signal rules to one idea. */
    private void consider(
        Candle c,
        IndicatorSnapshot snapshot,
        RegimeAssessment label,
        DetectedSetup idea,
        Instant now) {
      rollDay(now);
      if (in.marketClosed().test(now)) {
        skip("MARKET_CLOSED");
        return;
      }
      if (inBlackout(now)) {
        skip("EVENT_BLACKOUT");
        return;
      }
      if (DisciplineRules.lossLimitHit(
          pnlToday, DisciplineRules.lossLimit(dayStartEquity, discipline))) {
        skip("DAILY_LOSS_LIMIT");
        return;
      }
      if (DisciplineRules.tradesUsed(entriesToday, discipline)) {
        skip("TRADES_PER_DAY");
        return;
      }
      if (DisciplineRules.cooldownUntil(closedNewestFirst, discipline, now) != null) {
        skip("COOLDOWN");
        return;
      }
      SetupJudgement judgement =
          new SetupJudgement(
              true,
              idea.direction(),
              idea.setupType(),
              strategy.minConviction(),
              "-",
              idea.reason(),
              List.of(),
              null);
      MarketRegime regime = label == null ? MarketRegime.RANGING : label.regime();
      Evaluation evaluation;
      try {
        evaluation =
            idea.priceAction() != null
                ? evaluator.evaluatePriceAction(
                    judgement,
                    idea,
                    c.close(),
                    snapshot.atr14(),
                    in.instrument(),
                    strategy.targetPoints())
                : evaluator.evaluate(
                    judgement,
                    regime,
                    snapshot,
                    c.close(),
                    in.instrument(),
                    strategy.targetPoints());
      } catch (IllegalArgumentException e) {
        log.debug("Backtest idea at {} skipped: {}", now, e.getMessage());
        skip("NO_LEVELS");
        return;
      }
      if (evaluation instanceof Evaluation.Rejected rejected) {
        skip(rejected.reason().name());
        return;
      }
      TradeLevels levels = ((Evaluation.Accepted) evaluation).signal().levels();
      BigDecimal risk =
          DisciplineRules.allowedRisk(discipline, closedNewestFirst.peekFirst(), null);
      PositionSize sized =
          sizer.size(
              levels.entry(), levels.stop(), contractValue, equity, risk, discipline.maxLeverage());
      if (sized.contracts() == 0) {
        skip("SIZE_TOO_SMALL");
        return;
      }
      pending =
          new PendingEntry(
              idea.direction(),
              levels,
              sized,
              risk,
              BigDecimal.valueOf(snapshot.atr14()),
              now,
              now.plus(size));
    }

    /** The limit entry filled at its price. */
    private void fill(Candle c) {
      PendingEntry p = pending;
      pending = null;
      BigDecimal fee = in.fees().fee(p.levels().entry(), p.size().contracts(), contractValue, true);
      position = new Position(p, c.openTime(), size.multipliedBy(manager.timeStopBars()), fee);
      rollDay(c.openTime());
      entriesToday++;
    }

    /** The entry did not fill within one candle. */
    private void expire() {
      pending = null;
      notFilled++;
    }

    // ---- Management -----------------------------------------------------------------------

    /** Manages the open trade on one fine candle. */
    private void manage(Candle c) {
      Position p = position;
      Direction dir = p.dir();
      Instant at = closeOf(c);
      if (stopTouched(c)) {
        exitAll(stopFill(c), p.stopReason(), at);
        return;
      }
      BigDecimal favourable = dir == Direction.LONG ? c.high() : c.low();
      if (StopRules.reached(dir, favourable, p.plan.levels().target3())) {
        exitAll(withSlippage(dir, p.plan.levels().target3()), BacktestExitReason.TAKE_PROFIT, at);
        return;
      }
      if (p.target1At == null && StopRules.reached(dir, favourable, p.plan.levels().target1())) {
        onTarget1(c, at);
      }
      p.best = StopRules.better(dir, p.best, favourable);
      if (p.target1At == null && !at.isBefore(p.timeStopAt)) {
        exitAll(marketFill(dir, c.close()), BacktestExitReason.TIME_STOP, at);
      }
    }

    /** Target 1: part of the position off, then the stop to break-even if far enough. */
    private void onTarget1(Candle c, Instant at) {
      Position p = position;
      p.target1At = at;
      long take =
          BigDecimal.valueOf(p.open)
              .multiply(manager.partialFraction())
              .setScale(0, RoundingMode.FLOOR)
              .longValue();
      if (take >= 1 && take < p.open) {
        exitPart(take, withSlippage(p.dir(), p.plan.levels().target1()));
      }
      moveToBreakEven(c.close());
    }

    /** Moves the stop to break-even when it tightens and is not too close to the price. */
    private void moveToBreakEven(BigDecimal price) {
      Position p = position;
      BigDecimal be =
          StopRules.breakEven(p.dir(), p.plan.levels().entry(), manager.breakEvenBufferPct(), tick);
      if (StopRules.tightens(p.dir(), p.stop, be, tick)
          && StopRules.safeDistance(p.dir(), price, be, minGap(p))) {
        p.stop = be;
        p.breakEven = true;
      }
    }

    /** At a signal candle close after target 1: retry break-even, else trail. */
    private void atCandleClose(Candle c) {
      Position p = position;
      if (!p.breakEven) {
        moveToBreakEven(c.close());
        return;
      }
      BigDecimal extreme = p.dir() == Direction.LONG ? c.high() : c.low();
      p.best = StopRules.better(p.dir(), p.best, extreme);
      BigDecimal trail =
          StopRules.trailing(p.dir(), p.best, p.plan.atr(), manager.trailAtrMultiple(), tick);
      if (StopRules.tightens(p.dir(), p.stop, trail, tick)
          && StopRules.safeDistance(p.dir(), c.close(), trail, minGap(p))) {
        p.stop = trail;
        p.trailing = true;
      }
    }

    /** Smallest distance between a moved stop and the price. */
    private BigDecimal minGap(Position p) {
      return p.plan.atr().multiply(manager.minStopGapAtr());
    }

    // ---- Exits ----------------------------------------------------------------------------

    /** Sells (or buys back) part of the position; the trade stays open. */
    private void exitPart(long contracts, BigDecimal price) {
      Position p = position;
      BigDecimal move = price.subtract(p.plan.levels().entry());
      p.gross =
          p.gross.add(
              move.multiply(BigDecimal.valueOf((long) p.dir().sign() * contracts))
                  .multiply(contractValue));
      p.exitValue = p.exitValue.add(price.multiply(BigDecimal.valueOf(contracts)));
      p.fees = p.fees.add(in.fees().fee(price, contracts, contractValue, false));
      p.open -= contracts;
    }

    /** Closes the rest and books the trade. */
    private void exitAll(BigDecimal price, BacktestExitReason reason, Instant at) {
      Position p = position;
      exitPart(p.open, price);
      position = null;
      BigDecimal pnl = p.gross.subtract(p.fees).setScale(4, RoundingMode.HALF_UP);
      long contracts = p.plan.size().contracts();
      BigDecimal riskAmount = p.plan.size().riskAmount();
      BigDecimal r =
          riskAmount.signum() > 0
              ? pnl.divide(riskAmount, 2, RoundingMode.HALF_UP)
              : BigDecimal.ZERO;
      trades.add(
          new BacktestTrade(
              p.dir(),
              p.plan.signalAt(),
              p.openedAt,
              p.plan.levels().entry(),
              contracts,
              p.plan.levels().stop(),
              p.plan.levels().target1(),
              p.plan.levels().target3(),
              p.plan.riskPct(),
              riskAmount,
              p.target1At,
              at,
              p.exitValue
                  .divide(BigDecimal.valueOf(contracts), 8, RoundingMode.HALF_UP)
                  .stripTrailingZeros(),
              reason,
              p.fees.setScale(4, RoundingMode.HALF_UP),
              pnl,
              r));
      rollDay(at);
      equity = equity.add(pnl);
      pnlToday = pnlToday.add(pnl);
      closedNewestFirst.addFirst(
          new ClosedTrade(in.instrument().symbol(), at, pnl, p.plan.riskPct()));
      if (closedNewestFirst.size() > 20) {
        closedNewestFirst.removeLast();
      }
      curve.add(new EquityPoint(at, equity));
    }

    // ---- Prices ---------------------------------------------------------------------------

    /** Did the candle reach the stop? */
    private boolean stopTouched(Candle c) {
      Position p = position;
      return p.dir() == Direction.LONG
          ? c.low().compareTo(p.stop) <= 0
          : c.high().compareTo(p.stop) >= 0;
    }

    /** The stop's fill: the stop price, or the open when the candle opened beyond it (a gap). */
    private BigDecimal stopFill(Candle c) {
      Position p = position;
      boolean gapped =
          p.dir() == Direction.LONG
              ? c.open().compareTo(p.stop) < 0
              : c.open().compareTo(p.stop) > 0;
      return withSlippage(p.dir(), gapped ? c.open() : p.stop);
    }

    /** A market exit at a price, with slippage. */
    private BigDecimal marketFill(Direction dir, BigDecimal price) {
      return withSlippage(dir, price);
    }

    /** Moves an exit price against the trade by the configured ticks. */
    private BigDecimal withSlippage(Direction dir, BigDecimal price) {
      BigDecimal slip = tick.multiply(BigDecimal.valueOf(in.fees().slippageTicks()));
      return price.subtract(slip.multiply(BigDecimal.valueOf(dir.sign())));
    }

    /** Is the price inside the candle's range? */
    private static boolean touches(Candle c, BigDecimal price) {
      return c.low().compareTo(price) <= 0 && c.high().compareTo(price) >= 0;
    }

    // ---- Discipline bookkeeping -----------------------------------------------------------

    /** Starts a new trading day at 00:00 in the reset zone. */
    private void rollDay(Instant at) {
      LocalDate today = at.atZone(in.resetZone()).toLocalDate();
      if (!today.equals(day)) {
        day = today;
        dayStartEquity = equity;
        pnlToday = BigDecimal.ZERO;
        entriesToday = 0;
      }
    }

    /** Is {@code now} inside a high-impact event's blackout window? */
    private boolean inBlackout(Instant now) {
      Duration before = Duration.ofMinutes(strategy.blackoutBeforeMinutes());
      Duration after = Duration.ofMinutes(strategy.blackoutAfterMinutes());
      for (Instant event : in.highImpactEvents()) {
        if (!now.isBefore(event.minus(before)) && !now.isAfter(event.plus(after))) {
          return true;
        }
      }
      return false;
    }

    /** Counts a skipped idea. */
    private void skip(String reason) {
      skipped.merge(reason, 1, Integer::sum);
    }
  }
}
