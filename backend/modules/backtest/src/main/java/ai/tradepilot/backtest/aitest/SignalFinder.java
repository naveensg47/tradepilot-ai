package ai.tradepilot.backtest.aitest;

import ai.tradepilot.backtest.research.adopt.AdoptedStrategyRepository;
import ai.tradepilot.backtest.research.engine.SimulatedTrade;
import ai.tradepilot.backtest.research.search.CandidateResult;
import ai.tradepilot.backtest.research.search.ResearchInputs;
import ai.tradepilot.backtest.research.search.SearchStatus;
import ai.tradepilot.backtest.research.search.StrategyReplay;
import ai.tradepilot.backtest.research.search.StrategySearchRepository;
import ai.tradepilot.backtest.research.search.StrategySearchRun;
import ai.tradepilot.backtest.research.search.Verdict;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.strategy.AdoptedStrategy;
import ai.tradepilot.risk.discipline.DisciplineSettings;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.TreeSet;
import java.util.UUID;
import java.util.function.BiPredicate;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Finds past signals to ask the AI about (ADR-0142): first those of the strategies the trader uses,
 * then those of the other strategies the newest searches found worth using. The trades come from
 * the same replay as the daily health check, so finding them costs nothing.
 *
 * <p>The found strategies were chosen partly on these months, so their average result flatters
 * them. That does not matter here: the question is whether the trades the AI agrees with do better
 * than the ones it turns down.
 */
@Component
class SignalFinder {

  private static final Logger log = LoggerFactory.getLogger(SignalFinder.class);

  /** Searches looked at; one search covers one trade type since ADR-0139. */
  private static final int SEARCHES = 10;

  private final AdoptedStrategyRepository adopted;
  private final StrategySearchRepository searches;
  private final ResearchInputs inputs;
  private final Clock clock;

  /**
   * @param adopted strategies in use
   * @param searches stored searches
   * @param inputs candles, costs and limits
   * @param clock time source
   */
  SignalFinder(
      AdoptedStrategyRepository adopted,
      StrategySearchRepository searches,
      ResearchInputs inputs,
      Clock clock) {
    this.adopted = adopted;
    this.searches = searches;
    this.inputs = inputs;
    this.clock = clock;
  }

  /**
   * A signal and its moment.
   *
   * @param at the close it came at
   * @param signal the signal
   */
  record Found(Instant at, PastSignal signal) {}

  /**
   * Draws signals of one market.
   *
   * @param userId whose strategies
   * @param symbol the market
   * @param from start of the period
   * @param count how many are wanted
   * @param gap smallest time between two of them, so one market move does not count twice
   * @param used moments asked about before
   * @param usable whether a signal can be asked about
   * @param random source of chance
   * @param progress progress lines
   * @return the signals; fewer when there are not enough
   */
  List<Found> find(
      UUID userId,
      String symbol,
      Instant from,
      int count,
      Duration gap,
      Collection<Instant> used,
      BiPredicate<PastSignal, Instant> usable,
      Random random,
      Consumer<String> progress) {
    List<AdoptedStrategy> own =
        adopted.active(userId).stream().filter(s -> s.symbol().equals(symbol)).toList();
    List<Found> found = new ArrayList<>();
    TreeSet<Instant> taken = new TreeSet<>(used);
    for (List<AdoptedStrategy> strategies : List.of(own, others(userId, symbol, own))) {
      List<Found> signals = new ArrayList<>();
      for (AdoptedStrategy strategy : strategies) {
        signals.addAll(signals(userId, strategy, from, progress));
      }
      Collections.shuffle(signals, random);
      for (Found f : signals) {
        if (found.size() == count) {
          return found;
        }
        if (free(taken, f.at(), gap) && usable.test(f.signal(), f.at())) {
          taken.add(f.at());
          found.add(f);
        }
      }
    }
    log.info("Past signals of {}: {} of {} wanted", symbol, found.size(), count);
    return found;
  }

  /** Every finished trade of a strategy in the period, as a signal. */
  private List<Found> signals(
      UUID userId, AdoptedStrategy strategy, Instant from, Consumer<String> progress) {
    DisciplineSettings limits = inputs.limits(userId);
    int days = (int) Duration.between(from, clock.instant()).toDays() + 1;
    List<Found> out = new ArrayList<>();
    for (SimulatedTrade t : StrategyReplay.trades(inputs, strategy, limits, days, progress)) {
      // The entry is the next candle's open, which is the close the signal came at.
      Instant at = Instant.ofEpochSecond(t.entryTime());
      if (!at.isBefore(from) && t.reason() != SimulatedTrade.Exit.END_OF_DATA) {
        out.add(
            new Found(
                at,
                new PastSignal(
                    strategy, t.direction() > 0 ? Direction.LONG : Direction.SHORT, t.r())));
      }
    }
    return out;
  }

  /** Strategies found worth using that are not in use, each once. */
  private List<AdoptedStrategy> others(UUID userId, String symbol, List<AdoptedStrategy> own) {
    Map<String, AdoptedStrategy> found = new LinkedHashMap<>();
    for (StrategySearchRun run : searches.recent(userId, SEARCHES)) {
      if (run.status() != SearchStatus.DONE) {
        continue;
      }
      searches
          .find(userId, run.id())
          .map(StrategySearchRun::result)
          .ifPresent(result ->
              result.candidates().stream()
                  .filter(c -> c.symbol().equals(symbol))
                  .filter(c -> c.regime() == null && c.verdict() != Verdict.FAILED)
                  .forEach(c -> found.putIfAbsent(c.id(), strategy(c))));
    }
    own.forEach(s -> found.remove(s.candidateId()));
    return List.copyOf(found.values());
  }

  /** A search result as the strategy it would be in use. */
  private static AdoptedStrategy strategy(CandidateResult c) {
    return new AdoptedStrategy(
        0,
        c.symbol(),
        c.style(),
        c.family(),
        Timeframe.fromCode(c.timeframe()),
        c.params(),
        BigDecimal.valueOf(c.stopPoints()),
        BigDecimal.valueOf(c.targetPoints()),
        BigDecimal.valueOf(c.breakEvenAtR()),
        c.timeStopBars(),
        c.id(),
        null);
  }

  private static boolean free(TreeSet<Instant> taken, Instant at, Duration gap) {
    return Optional.ofNullable(taken.floor(at))
            .map(b -> Duration.between(b, at).compareTo(gap) >= 0)
            .orElse(true)
        && Optional.ofNullable(taken.ceiling(at))
            .map(a -> Duration.between(at, a).compareTo(gap) >= 0)
            .orElse(true);
  }
}
