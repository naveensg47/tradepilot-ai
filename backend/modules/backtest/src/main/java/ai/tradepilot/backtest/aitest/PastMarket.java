package ai.tradepilot.backtest.aitest;

import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.judge.SetupRequest;
import ai.tradepilot.analysis.setup.Bars;
import ai.tradepilot.backtest.research.engine.CostModel;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Instrument;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.signal.decision.Evaluation;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/**
 * One market's past, ready to be asked about and scored (ADR-0137).
 *
 * @param instrument tick and contract size
 * @param candles all candle sizes
 * @param bars the 5 minute candles, for following trades
 * @param costs fees, spread, slippage and funding
 * @param reader rebuilds reads and checks plans
 */
public record PastMarket(
    Instrument instrument, PastCandles candles, Bars bars, CostModel costs, PastReader reader) {

  /** The market's symbol. */
  public String symbol() {
    return instrument.symbol();
  }

  /**
   * The live read as it would have been at a past candle close.
   *
   * @param at the close
   * @return the facts, or empty when too few candles are stored
   */
  public Optional<SetupRequest> read(Instant at) {
    return reader.read(this, at);
  }

  /**
   * What live trading asks about a strategy's signal (ADR-0142).
   *
   * @param signal the signal
   * @param at the close it came at
   * @return the facts, or empty when too few candles are stored
   */
  Optional<SetupRequest> signal(PastSignal signal, Instant at) {
    return reader.signal(this, signal, at);
  }

  /**
   * Whether live trading would take a signal after the AI's verdict.
   *
   * @param signal the signal
   * @param verdict the verdict
   * @return {@code true} when it would
   */
  boolean agrees(PastSignal signal, SetupJudgement verdict) {
    return reader.agrees(signal, verdict);
  }

  /**
   * Checks a plan with the live rules as they stood at a past moment.
   *
   * @param judgement the AI's plan
   * @param entry the entry price
   * @param at the moment of entry
   * @param atr the 5 minute range at the read
   * @return accepted with the stop and targets that would be traded, or refused
   */
  public Evaluation check(SetupJudgement judgement, BigDecimal entry, Instant at, double atr) {
    return reader.check(this, judgement, entry, at, atr);
  }

  /**
   * The newest candles that had closed by a past moment.
   *
   * @param frame candle size
   * @param at the moment
   * @param limit most candles
   * @return oldest first
   */
  public List<Candle> known(Timeframe frame, Instant at, int limit) {
    return candles.at(at).findLatest(symbol(), frame, at, limit);
  }
}
