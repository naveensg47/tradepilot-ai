package ai.tradepilot.backtest.research.adopt;

import ai.tradepilot.backtest.research.adopt.StrategyTrial.Outcome;
import ai.tradepilot.backtest.research.adopt.StrategyTrial.Practice;
import ai.tradepilot.backtest.research.engine.SimulatedTrade;
import ai.tradepilot.backtest.research.search.ResearchInputs;
import ai.tradepilot.backtest.research.search.StrategyReplay;
import ai.tradepilot.common.schedule.SlowJobs;
import ai.tradepilot.common.strategy.AdoptedStrategy;
import ai.tradepilot.common.strategy.StrategyNickname;
import ai.tradepilot.risk.discipline.DisciplineSettings;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Follows newly adopted strategies through their trial (ADR-0148).
 *
 * <p>The practice trades are a replay of the real market's candles since the strategy was adopted,
 * with full costs: the same replay as the daily health check. So nothing is missed while the
 * computer sleeps, and the AI is never asked.
 *
 * <p>When the days are over the strategy starts by itself, also when it had no trade: a few days
 * can only show that something is badly wrong, not that a strategy is good. It keeps practising
 * only while its finished practice trades lost {@link TrialSettings#maxLossR()} or more.
 */
@Service
public class StrategyTrialService {

  private static final Logger log = LoggerFactory.getLogger(StrategyTrialService.class);

  /** Days of candles loaded before the trial began, on top of the indicator warm-up. */
  private static final int SPARE_DAYS = 7;

  private final AdoptedStrategyRepository adopted;
  private final StrategyTrialRepository trials;
  private final ResearchInputs inputs;
  private final TrialSettings settings;
  private final Clock clock;

  /**
   * @param adopted strategies in use
   * @param trials stored trials
   * @param inputs candles, labels, costs and limits for the replay
   * @param settings length and loss limit
   * @param clock time source
   */
  public StrategyTrialService(
      AdoptedStrategyRepository adopted,
      StrategyTrialRepository trials,
      ResearchInputs inputs,
      TrialSettings settings,
      Clock clock) {
    this.adopted = adopted;
    this.trials = trials;
    this.inputs = inputs;
    this.settings = settings;
    this.clock = clock;
  }

  /**
   * How the trial of a strategy, or of a whole playbook, is going.
   *
   * @param day the day it is in, from 1 to {@code days}
   * @param days how many days it lasts
   * @param endsAt when it may start trading at the earliest
   * @param practice its practice trades, all parts of a playbook together
   * @param extended the days are over, but practice lost too much, so it keeps practising
   */
  public record Progress(int day, int days, Instant endsAt, Practice practice, boolean extended) {}

  /** Every hour: replays the strategies on trial and starts those whose days are over. */
  @Scheduled(
      scheduler = SlowJobs.SCHEDULER,
      initialDelayString = "${tradepilot.research.trial.first-check:PT2M}",
      fixedDelayString = "${tradepilot.research.trial.check-every:PT1H}")
  public void checkAll() {
    for (UUID userId : adopted.usersWithActive()) {
      try {
        check(userId);
      } catch (RuntimeException e) {
        log.error("Could not check the strategies on trial of one account", e);
      }
    }
  }

  /**
   * Checks the trials of one account.
   *
   * @param userId owner
   */
  void check(UUID userId) {
    Map<Long, StrategyTrial> running = running(userId);
    if (running.isEmpty()) {
      return;
    }
    DisciplineSettings limits = inputs.limits(userId);
    for (List<AdoptedStrategy> group : groups(userId, running)) {
      try {
        checkGroup(group, running, limits);
      } catch (RuntimeException e) {
        // No result is not a good result: it stays on trial and is checked again next hour.
        log.warn("Could not replay {} on trial; trying again later", name(group), e);
      }
    }
  }

  /**
   * How the running trials of one account are going.
   *
   * @param userId owner
   * @return by adoption id; the parts of a playbook share one progress
   */
  public Map<Long, Progress> progress(UUID userId) {
    Map<Long, StrategyTrial> running = running(userId);
    Map<Long, Progress> out = new HashMap<>();
    if (running.isEmpty()) {
      return out;
    }
    Instant now = clock.instant();
    for (List<AdoptedStrategy> group : groups(userId, running)) {
      StrategyTrial first = running.get(group.getFirst().id());
      Practice practice =
          group.stream()
              .map(a -> running.get(a.id()).practice())
              .reduce(Practice.NONE, Practice::plus);
      int days = (int) Math.max(1, Duration.between(first.startedAt(), first.endsAt()).toDays());
      int day = (int) Math.min(days, Duration.between(first.startedAt(), now).toDays() + 1);
      boolean extended = !now.isBefore(first.endsAt()) && settings.lostTooMuch(practice.totalR());
      Progress p = new Progress(day, days, first.endsAt(), practice, extended);
      group.forEach(a -> out.put(a.id(), p));
    }
    return out;
  }

  /**
   * Ends a trial early because the trader says so; for a playbook part, of the whole playbook.
   *
   * @param userId owner
   * @param adoptedStrategyId the adoption
   * @return {@code false} when it is not on trial
   */
  public boolean startNow(UUID userId, long adoptedStrategyId) {
    for (List<AdoptedStrategy> group : groups(userId, running(userId))) {
      if (group.stream().anyMatch(a -> a.id() == adoptedStrategyId)) {
        boolean done = trials.finish(ids(group), Outcome.STARTED_BY_TRADER, clock.instant()) > 0;
        if (done) {
          log.info("Trial of {} ended by the trader; it trades from now on", name(group));
        }
        return done;
      }
    }
    return false;
  }

  /** Replays one strategy, or every part of a playbook, and starts it when its days are over. */
  private void checkGroup(
      List<AdoptedStrategy> group, Map<Long, StrategyTrial> running, DisciplineSettings limits) {
    Instant now = clock.instant();
    // Every part is replayed before anything is stored: a playbook is stored whole or not at all,
    // and a trial that is over ends right after its result is stored (the alerts rely on it).
    Map<Long, Practice> results = new LinkedHashMap<>();
    for (AdoptedStrategy part : group) {
      results.put(part.id(), practice(part, running.get(part.id()).startedAt(), limits, now));
    }
    results.forEach((id, practice) -> trials.record(id, practice, now));
    Practice total = results.values().stream().reduce(Practice.NONE, Practice::plus);
    if (now.isBefore(running.get(group.getFirst().id()).endsAt())) {
      log.debug("{} is on trial: {}", name(group), total);
    } else if (settings.lostTooMuch(total.totalR())) {
      log.info("{} keeps practising, practice lost too much: {}", name(group), total);
    } else {
      trials.finish(ids(group), Outcome.PASSED, now);
      log.info("Trial of {} is over, it trades from now on: {}", name(group), total);
    }
  }

  /** The trades a strategy would have made since its trial began. */
  private Practice practice(
      AdoptedStrategy strategy, Instant since, DisciplineSettings limits, Instant now) {
    int days = (int) Duration.between(since, now).toDays() + SPARE_DAYS;
    List<SimulatedTrade> trades =
        StrategyReplay.tradesSince(
            inputs, strategy, limits, days, since, line -> log.debug("Strategy trial: {}", line));
    Practice sum = Practice.NONE;
    for (SimulatedTrade t : trades) {
      boolean open = t.reason() == SimulatedTrade.Exit.END_OF_DATA;
      sum =
          sum.plus(open ? new Practice(1, 0, 0, 0) : new Practice(0, 1, t.r() > 0 ? 1 : 0, t.r()));
    }
    return sum;
  }

  private Map<Long, StrategyTrial> running(UUID userId) {
    return trials.running(userId).stream()
        .collect(Collectors.toMap(StrategyTrial::adoptedStrategyId, Function.identity()));
  }

  /** The strategies on trial, the parts of a playbook together. */
  private Collection<List<AdoptedStrategy>> groups(UUID userId, Map<Long, StrategyTrial> running) {
    return adopted.active(userId).stream()
        .filter(a -> running.containsKey(a.id()))
        .collect(
            Collectors.groupingBy(
                a -> a.symbol() + "|" + a.style(), LinkedHashMap::new, Collectors.toList()))
        .values();
  }

  private static List<Long> ids(List<AdoptedStrategy> group) {
    return group.stream().map(AdoptedStrategy::id).toList();
  }

  /** For the log, for example "Copper Bison (BTCUSD SWING)". */
  private static String name(List<AdoptedStrategy> group) {
    AdoptedStrategy a = group.getFirst();
    return "%s (%s %s)".formatted(StrategyNickname.of(a), a.symbol(), a.style());
  }
}
