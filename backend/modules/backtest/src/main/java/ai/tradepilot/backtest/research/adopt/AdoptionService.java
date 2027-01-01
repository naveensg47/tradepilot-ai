package ai.tradepilot.backtest.research.adopt;

import ai.tradepilot.backtest.research.search.CandidateResult;
import ai.tradepilot.backtest.research.search.PlaybookResult;
import ai.tradepilot.backtest.research.search.StrategySearchRepository;
import ai.tradepilot.backtest.research.search.StrategySearchRun;
import ai.tradepilot.backtest.research.search.Verdict;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.strategy.AdoptedStrategies;
import ai.tradepilot.common.strategy.AdoptedStrategy;
import ai.tradepilot.common.strategy.StrategyInForce;
import ai.tradepilot.signal.style.TradeTypeSettings;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Adopting a strategy found by a search for one instrument and style, and stopping its use (Phase
 * 3c, ADR-0030). Also the {@link AdoptedStrategies} port the live pipeline reads.
 *
 * <p>Only one strategy, or one regime playbook (ADR-0032), per instrument and style is in use;
 * adopting another replaces it, and the old one is kept with the time it was replaced. A strategy
 * that failed on unseen months cannot be adopted: the point of the search is to stop trading what
 * only worked in the past.
 *
 * <p>A strategy that is new to its place starts on trial: it practises for some days before it may
 * place orders (ADR-0148).
 */
@Service
public class AdoptionService implements AdoptedStrategies {

  private static final Logger log = LoggerFactory.getLogger(AdoptionService.class);

  private final AdoptedStrategyRepository adopted;
  private final StrategySearchRepository searches;
  private final AdoptionRecordRepository records;
  private final StrategyTrialRepository trials;
  private final TrialSettings trial;
  private final Clock clock;
  private TradeTypeSettings tradeTypes = TradeTypeSettings.defaults();

  /**
   * @param adopted adoption storage
   * @param searches stored searches
   * @param records the permanent adoption record (R14)
   * @param trials trials of new strategies
   * @param trial how long a trial lasts
   * @param clock time source
   */
  public AdoptionService(
      AdoptedStrategyRepository adopted,
      StrategySearchRepository searches,
      AdoptionRecordRepository records,
      StrategyTrialRepository trials,
      TrialSettings trial,
      Clock clock) {
    this.adopted = adopted;
    this.searches = searches;
    this.records = records;
    this.trials = trials;
    this.trial = trial;
    this.clock = clock;
  }

  /**
   * Leaves out trade types a market does not take (ADR-0193).
   *
   * @param settings the types each market takes
   */
  @Autowired(required = false)
  public void useTradeTypes(TradeTypeSettings settings) {
    this.tradeTypes = settings == null ? TradeTypeSettings.defaults() : settings;
  }

  /** Refuses a strategy of a trade type its market does not take. */
  private void refuseClosedType(String symbol, TradingStyle style) {
    tradeTypes
        .closedReason(symbol, style)
        .ifPresent(why -> {
          throw new IllegalStateException(why + " So it cannot be adopted.");
        });
  }

  /**
   * Adopts one strategy from a finished search, by the trader.
   *
   * @param userId account owner
   * @param searchId the search
   * @param candidateId the strategy's id in that search
   * @return the adoption
   */
  @Transactional
  public AdoptedStrategy adopt(UUID userId, long searchId, String candidateId) {
    return adopt(userId, searchId, candidateId, AdoptionActor.TRADER, "Adopted in the app.");
  }

  /**
   * Adopts one strategy from a finished search.
   *
   * @param userId account owner
   * @param searchId the search
   * @param candidateId the strategy's id in that search
   * @param actor who adopts it (R14)
   * @param reason why, in plain words, for the record
   * @return the adoption
   * @throws IllegalArgumentException when the search or strategy does not exist
   * @throws IllegalStateException when the strategy failed on unseen months
   */
  @Transactional
  public AdoptedStrategy adopt(
      UUID userId, long searchId, String candidateId, AdoptionActor actor, String reason) {
    StrategySearchRun search =
        searches
            .find(userId, searchId)
            .filter(s -> s.result() != null)
            .orElseThrow(() -> new IllegalArgumentException("No finished search " + searchId));
    CandidateResult candidate =
        search.result().candidates().stream()
            .filter(c -> c.id().equals(candidateId))
            .findFirst()
            .orElseThrow(() ->
                new IllegalArgumentException("No strategy " + candidateId + " in that search"));
    refuseClosedType(candidate.symbol(), candidate.style());
    if (candidate.verdict() == Verdict.FAILED) {
      throw new IllegalStateException(
          "This strategy lost money on the months it had not seen, so it cannot be adopted.");
    }
    Instant now = clock.instant();
    String rules = search.result().rulesVersion();
    recordRetired(userId, candidate.symbol(), candidate.style(), actor, "Replaced: " + reason, now);
    int replaced = adopted.retireActive(userId, candidate.symbol(), candidate.style(), now);
    AdoptedStrategy saved = adopted.save(userId, searchId, candidate, null, now);
    recordAdopted(userId, saved, searchId, rules, actor, reason, now);
    startTrial(userId, List.of(saved), now);
    log.info(
        "Adopted strategy {} for {} {}: {} {} {} stop {} target {}{}",
        candidate.id(),
        candidate.symbol(),
        candidate.style(),
        candidate.family(),
        candidate.params(),
        candidate.timeframe(),
        candidate.stopPoints(),
        candidate.targetPoints(),
        replaced > 0 ? " (replaced the previous one)" : "");
    return saved;
  }

  /**
   * Adopts a regime playbook from a finished search for its instrument and style (ADR-0032): every
   * part is stored with its market kind, replacing whatever that instrument and style used before.
   *
   * @param userId owner
   * @param searchId the search
   * @param playbookId the playbook's id in that search
   * @return the adopted parts, trending first
   */
  @Transactional
  public List<AdoptedStrategy> adoptPlaybook(UUID userId, long searchId, String playbookId) {
    return adoptPlaybook(userId, searchId, playbookId, AdoptionActor.TRADER, "Adopted in the app.");
  }

  /**
   * Adopts a regime playbook, by the given actor (R14).
   *
   * @param userId owner
   * @param searchId the search
   * @param playbookId the playbook's id in that search
   * @param actor who adopts it
   * @param reason why, in plain words, for the record
   * @return the adopted parts, trending first
   * @throws IllegalArgumentException when the search or playbook does not exist
   * @throws IllegalStateException when the playbook failed on the unseen months
   */
  @Transactional
  public List<AdoptedStrategy> adoptPlaybook(
      UUID userId, long searchId, String playbookId, AdoptionActor actor, String reason) {
    StrategySearchRun search =
        searches
            .find(userId, searchId)
            .filter(s -> s.result() != null)
            .orElseThrow(() -> new IllegalArgumentException("No finished search " + searchId));
    List<PlaybookResult> found =
        search.result().playbooks() == null ? List.of() : search.result().playbooks();
    PlaybookResult playbook =
        found.stream()
            .filter(p -> p.id().equals(playbookId))
            .findFirst()
            .orElseThrow(() ->
                new IllegalArgumentException("No playbook " + playbookId + " in that search"));
    refuseClosedType(playbook.symbol(), playbook.style());
    if (playbook.verdict() == Verdict.FAILED) {
      throw new IllegalStateException(
          "This playbook lost money on the months it had not seen, so it cannot be adopted.");
    }
    Instant now = clock.instant();
    String rules = search.result().rulesVersion();
    recordRetired(userId, playbook.symbol(), playbook.style(), actor, "Replaced: " + reason, now);
    int replaced = adopted.retireActive(userId, playbook.symbol(), playbook.style(), now);
    List<AdoptedStrategy> saved = new ArrayList<>();
    for (CandidateResult part : playbook.parts()) {
      AdoptedStrategy one = adopted.save(userId, searchId, part, playbook.id(), now);
      recordAdopted(userId, one, searchId, rules, actor, reason, now);
      saved.add(one);
    }
    startTrial(userId, saved, now);
    log.info(
        "Adopted playbook {} for {} {} on {} candles: trending {}, sideways {}{}",
        playbook.id(),
        playbook.symbol(),
        playbook.style(),
        playbook.timeframe(),
        playbook.trending() == null ? "stand aside" : describe(playbook.trending()),
        playbook.ranging() == null ? "stand aside" : describe(playbook.ranging()),
        replaced > 0 ? " (replaced what was in use)" : "");
    return saved;
  }

  /**
   * Puts a new strategy, or every part of a new playbook, on trial. One that already traded in this
   * place before is not new and trades at once.
   */
  private void startTrial(UUID userId, List<AdoptedStrategy> parts, Instant now) {
    if (!trial.enabled() || parts.stream().allMatch(p -> trials.tradedBefore(userId, p))) {
      return;
    }
    Instant ends = now.plus(trial.length());
    parts.forEach(p -> trials.start(p.id(), now, ends));
    log.info(
        "{} {} strategy is on trial until {}",
        parts.getFirst().symbol(),
        parts.getFirst().style(),
        ends);
  }

  /** A short description of a part for the log. */
  private static String describe(CandidateResult c) {
    return "%s %s stop %s target %s%s"
        .formatted(
            c.family(),
            c.params(),
            c.stopPoints(),
            c.targetPoints(),
            c.withTrendOnly() ? " with the trend only" : "");
  }

  /**
   * Stops using an adopted strategy; the style's defaults apply again.
   *
   * @param userId owner
   * @param id adoption id
   * @return {@code true} if one was in use and is now stopped
   */
  @Transactional
  public boolean retire(UUID userId, long id) {
    return retire(userId, id, AdoptionActor.TRADER, "Stopped in the app.");
  }

  /**
   * Stops using an adopted strategy (and the rest of its playbook), by the given actor (R14).
   *
   * @param userId owner
   * @param id adoption id
   * @param actor who stops it
   * @param reason why, in plain words, for the record
   * @return {@code true} if one was in use and is now stopped
   */
  @Transactional
  public boolean retire(UUID userId, long id, AdoptionActor actor, String reason) {
    Instant now = clock.instant();
    List<AdoptedStrategy> before = adopted.active(userId);
    AdoptedStrategy target = before.stream().filter(a -> a.id() == id).findFirst().orElse(null);
    boolean done = adopted.retire(userId, id, now);
    if (done && target != null) {
      for (AdoptedStrategy a : before) {
        boolean sameBook =
            a.id() == id
                || (target.playbookId() != null && target.playbookId().equals(a.playbookId()));
        if (sameBook) {
          records.append(userId, line(AdoptionRecord.RETIRED, a, null, null, actor, reason, now));
        }
      }
      log.info("Adopted strategy {} retired by {}: {}", id, actor, reason);
    }
    return done;
  }

  /** Records the retirement of whatever is in use for an instrument and style. */
  private void recordRetired(
      UUID userId,
      String symbol,
      TradingStyle style,
      AdoptionActor actor,
      String reason,
      Instant now) {
    for (AdoptedStrategy a : adopted.active(userId)) {
      if (a.symbol().equals(symbol) && a.style() == style) {
        records.append(userId, line(AdoptionRecord.RETIRED, a, null, null, actor, reason, now));
      }
    }
  }

  /** Records an adoption. */
  private void recordAdopted(
      UUID userId,
      AdoptedStrategy a,
      long searchId,
      String rules,
      AdoptionActor actor,
      String reason,
      Instant now) {
    records.append(userId, line(AdoptionRecord.ADOPTED, a, searchId, rules, actor, reason, now));
  }

  /** One record line about an adoption. */
  private static AdoptionRecord line(
      String action,
      AdoptedStrategy a,
      Long searchId,
      String rules,
      AdoptionActor actor,
      String reason,
      Instant now) {
    return new AdoptionRecord(
        null,
        action,
        actor,
        a.id(),
        a.symbol(),
        a.style().name(),
        searchId,
        a.candidateId(),
        a.playbookId(),
        rules,
        reason,
        now);
  }

  /**
   * The account's newest adoption record lines (R14).
   *
   * @param userId account
   * @param limit most lines
   * @return newest first
   */
  public List<AdoptionRecord> history(UUID userId, int limit) {
    return records.newest(userId, limit);
  }

  /**
   * Whether the trader picked this strategy by hand (Naveen 2026-12-17: the AI adapts the strategy,
   * and the trader can override it manually). The daily health check never replaces or stops such a
   * pick; it only suggests.
   *
   * @param userId account
   * @param adoptedStrategyId the adoption
   * @return {@code true} when its ADOPTED line names the trader
   */
  public boolean chosenByTrader(UUID userId, long adoptedStrategyId) {
    return records.adoptedBy(userId, adoptedStrategyId).orElse(null) == AdoptionActor.TRADER;
  }

  /** {@inheritDoc} */
  @Override
  public Optional<AdoptedStrategy> active(UUID userId, String symbol, TradingStyle style) {
    return adopted.active(userId).stream()
        .filter(a -> a.symbol().equals(symbol) && a.style() == style)
        .findFirst();
  }

  /** {@inheritDoc} */
  @Override
  public List<AdoptedStrategy> active(UUID userId) {
    return adopted.active(userId);
  }

  /** {@inheritDoc} */
  @Override
  public Optional<StrategyInForce> forSignals(String symbol, TradingStyle style) {
    List<AdoptedStrategy> parts = adopted.newestInForce(symbol, style);
    if (parts.isEmpty()) {
      return Optional.empty();
    }
    try {
      return Optional.of(new StrategyInForce(parts));
    } catch (IllegalArgumentException e) {
      // Should not happen (adopting retires the rest); trade the style's own rules, loudly.
      log.error(
          "Adoptions in use for {} {} do not form one strategy or playbook: {}",
          symbol,
          style,
          e.getMessage());
      return Optional.empty();
    }
  }

  /** {@inheritDoc} */
  @Override
  public boolean onTrial(long adoptedStrategyId) {
    return trials.onTrial(adoptedStrategyId);
  }

  /**
   * Maps a search result to the shared adopted-strategy shape.
   *
   * @param id adoption id
   * @param c the strategy
   * @param adoptedAt when
   * @param playbookId the playbook it belongs to, or {@code null}
   * @return the adopted strategy
   */
  static AdoptedStrategy toAdopted(
      long id, CandidateResult c, Instant adoptedAt, String playbookId) {
    return new AdoptedStrategy(
        id,
        c.symbol(),
        c.style(),
        c.family(),
        Timeframe.fromCode(c.timeframe()),
        c.params(),
        BigDecimal.valueOf(c.stopPoints()).stripTrailingZeros(),
        BigDecimal.valueOf(c.targetPoints()).stripTrailingZeros(),
        BigDecimal.valueOf(c.breakEvenAtR()).stripTrailingZeros(),
        c.timeStopBars(),
        c.id(),
        adoptedAt,
        playbookId == null ? null : c.regime(),
        c.withTrendOnly(),
        c.regime() == null ? null : playbookId);
  }
}
