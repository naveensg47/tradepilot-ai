package ai.tradepilot.backtest.research.league;

import ai.tradepilot.backtest.research.adopt.AdoptedStrategyRepository;
import ai.tradepilot.backtest.research.engine.SimulatedTrade;
import ai.tradepilot.backtest.research.search.CandidateResult;
import ai.tradepilot.backtest.research.search.PlaybookResult;
import ai.tradepilot.backtest.research.search.ResearchInputs;
import ai.tradepilot.backtest.research.search.SearchResult;
import ai.tradepilot.backtest.research.search.StrategyReplay;
import ai.tradepilot.backtest.research.search.StrategySearchRepository;
import ai.tradepilot.backtest.research.search.StrategySearchRun;
import ai.tradepilot.backtest.research.search.Verdict;
import ai.tradepilot.common.strategy.AdoptedStrategy;
import ai.tradepilot.risk.discipline.DisciplineSettings;
import ai.tradepilot.signal.style.TradeTypeSettings;
import ai.tradepilot.workshop.PlayedTrade;
import ai.tradepilot.workshop.StrategyAccount;
import ai.tradepilot.workshop.StrategyCard;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

/**
 * Bitcoin and gold in the strategy league (ADR-0201). It only reads: searching, adopting and
 * trading stay with the Delta account's own tools. Trades are the replay of the daily health check
 * and the strategy trial: real market candles, full costs and the account's limits.
 */
@Component
public class DeltaLeague implements StrategyAccount {

  /** Key of the account. */
  public static final String KEY = "delta";

  private static final Logger log = LoggerFactory.getLogger(DeltaLeague.class);

  private static final Stake STAKE = new Stake("USD", 10_000, 100);

  private static final List<Market> MARKETS =
      List.of(new Market("BTCUSD", "Bitcoin"), new Market("XAUTUSD", "Gold"));

  /** Days of candles loaded before the start, on top of the indicator warm-up. */
  private static final int SPARE_DAYS = 7;

  private final AdoptedStrategyRepository adopted;
  private final StrategySearchRepository searches;
  private final ResearchInputs inputs;
  private final TradeTypeSettings tradeTypes;
  private final Clock clock;

  /**
   * @param adopted strategies in use
   * @param searches where others are found
   * @param inputs candles, costs and limits for the replay
   * @param tradeTypes the trade types each market takes
   * @param clock time source
   */
  public DeltaLeague(
      AdoptedStrategyRepository adopted,
      StrategySearchRepository searches,
      ResearchInputs inputs,
      ObjectProvider<TradeTypeSettings> tradeTypes,
      Clock clock) {
    this.adopted = adopted;
    this.searches = searches;
    this.inputs = inputs;
    this.tradeTypes = tradeTypes.getIfAvailable(TradeTypeSettings::defaults);
    this.clock = clock;
  }

  /** {@inheritDoc} */
  @Override
  public String key() {
    return KEY;
  }

  /** {@inheritDoc} */
  @Override
  public List<Market> markets() {
    return MARKETS;
  }

  /** {@inheritDoc} */
  @Override
  public Stake stake() {
    return STAKE;
  }

  /** {@inheritDoc} The Delta account has a search of its own (ADR-0030). */
  @Override
  public boolean searches() {
    return false;
  }

  /** {@inheritDoc} */
  @Override
  public List<StrategyCard> regulars() {
    return adopted.usersWithActive().stream()
        .flatMap(user ->
            adopted.active(user).stream()
                .collect(Collectors.groupingBy(a -> a.symbol() + "|" + a.style()))
                .values()
                .stream())
        .map(DeltaCards::card)
        .toList();
  }

  /** {@inheritDoc} What the newest search found and did not fail on newer prices. */
  @Override
  public List<StrategyCard> hopefuls() {
    Optional<SearchResult> found = searches.newestDone().map(StrategySearchRun::result);
    if (found.isEmpty()) {
      return List.of();
    }
    record Found(StrategyCard card, Verdict verdict, double average) {}
    List<Found> all = new ArrayList<>();
    for (CandidateResult c : found.get().candidates()) {
      all.add(new Found(DeltaCards.card(c), c.verdict(), c.unseen().avgR()));
    }
    List<PlaybookResult> playbooks = found.get().playbooks();
    for (PlaybookResult p : playbooks == null ? List.<PlaybookResult>of() : playbooks) {
      all.add(new Found(DeltaCards.card(p), p.verdict(), p.unseen().avgR()));
    }
    return all.stream()
        .filter(f -> f.verdict() != Verdict.FAILED)
        .filter(f -> tradeTypes.closedReason(f.card().market(), f.card().type()).isEmpty())
        .sorted(
            Comparator.comparing(Found::verdict)
                .thenComparing(Comparator.comparingDouble(Found::average).reversed()))
        .map(Found::card)
        .toList();
  }

  /** {@inheritDoc} */
  @Override
  public List<PlayedTrade> playSince(StrategyCard card, Instant since) {
    DisciplineSettings limits = inputs.limits(trader());
    int days = (int) Duration.between(since, clock.instant()).toDays() + SPARE_DAYS;
    List<SimulatedTrade> trades = new ArrayList<>();
    for (AdoptedStrategy part : DeltaCards.parts(card)) {
      trades.addAll(
          StrategyReplay.tradesSince(
              inputs, part, limits, days, since, line -> log.debug("League: {}", line)));
    }
    return oneAtATime(trades);
  }

  /** The parts of a playbook share one place, so a trade waits for the one before it. */
  static List<PlayedTrade> oneAtATime(List<SimulatedTrade> trades) {
    List<PlayedTrade> out = new ArrayList<>();
    long free = Long.MIN_VALUE;
    List<SimulatedTrade> sorted =
        trades.stream().sorted(Comparator.comparingLong(SimulatedTrade::entryTime)).toList();
    for (SimulatedTrade t : sorted) {
      if (t.entryTime() < free) {
        continue;
      }
      free = t.exitTime();
      if (t.reason() == SimulatedTrade.Exit.END_OF_DATA) {
        // Still running: it counts when it has ended.
        break;
      }
      out.add(
          new PlayedTrade(
              Instant.ofEpochSecond(t.entryTime()),
              Instant.ofEpochSecond(t.exitTime()),
              t.direction(),
              t.entryPrice(),
              t.exitPrice(),
              t.r(),
              t.costR(),
              t.reason().name()));
    }
    return out;
  }

  /** Whose limits count: the app serves one trader. */
  private UUID trader() {
    return adopted.usersWithActive().stream()
        .findFirst()
        .or(() -> searches.newestDone().map(StrategySearchRun::userId))
        .orElseThrow(() -> new IllegalStateException("No strategy search or strategy in use yet"));
  }
}
