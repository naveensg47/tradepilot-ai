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
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
 */
@Service
public class AdoptionService implements AdoptedStrategies {

  private static final Logger log = LoggerFactory.getLogger(AdoptionService.class);

  private final AdoptedStrategyRepository adopted;
  private final StrategySearchRepository searches;
  private final Clock clock;

  /**
   * @param adopted adoption storage
   * @param searches stored searches
   * @param clock time source
   */
  public AdoptionService(
      AdoptedStrategyRepository adopted, StrategySearchRepository searches, Clock clock) {
    this.adopted = adopted;
    this.searches = searches;
    this.clock = clock;
  }

  /**
   * Adopts one strategy from a finished search.
   *
   * @param userId account owner
   * @param searchId the search
   * @param candidateId the strategy's id in that search
   * @return the adoption
   * @throws IllegalArgumentException when the search or strategy does not exist
   * @throws IllegalStateException when the strategy failed on unseen months
   */
  @Transactional
  public AdoptedStrategy adopt(UUID userId, long searchId, String candidateId) {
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
    if (candidate.verdict() == Verdict.FAILED) {
      throw new IllegalStateException(
          "This strategy lost money on the months it had not seen, so it cannot be adopted.");
    }
    Instant now = clock.instant();
    int replaced = adopted.retireActive(userId, candidate.symbol(), candidate.style(), now);
    AdoptedStrategy saved = adopted.save(userId, searchId, candidate, null, now);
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
   * @throws IllegalArgumentException when the search or playbook does not exist
   * @throws IllegalStateException when the playbook failed on the unseen months
   */
  @Transactional
  public List<AdoptedStrategy> adoptPlaybook(UUID userId, long searchId, String playbookId) {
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
    if (playbook.verdict() == Verdict.FAILED) {
      throw new IllegalStateException(
          "This playbook lost money on the months it had not seen, so it cannot be adopted.");
    }
    Instant now = clock.instant();
    int replaced = adopted.retireActive(userId, playbook.symbol(), playbook.style(), now);
    List<AdoptedStrategy> saved = new ArrayList<>();
    for (CandidateResult part : playbook.parts()) {
      saved.add(adopted.save(userId, searchId, part, playbook.id(), now));
    }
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
  public boolean retire(UUID userId, long id) {
    boolean done = adopted.retire(userId, id, clock.instant());
    if (done) {
      log.info("Adopted strategy {} retired by its owner", id);
    }
    return done;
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
