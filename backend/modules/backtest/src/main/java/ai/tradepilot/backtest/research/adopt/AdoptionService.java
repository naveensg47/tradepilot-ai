package ai.tradepilot.backtest.research.adopt;

import ai.tradepilot.backtest.research.search.CandidateResult;
import ai.tradepilot.backtest.research.search.StrategySearchRepository;
import ai.tradepilot.backtest.research.search.StrategySearchRun;
import ai.tradepilot.backtest.research.search.Verdict;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.strategy.AdoptedStrategies;
import ai.tradepilot.common.strategy.AdoptedStrategy;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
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
 * <p>Only one strategy per instrument and style is in use; adopting another replaces it, and the
 * old one is kept with the time it was replaced. A strategy that failed on unseen months cannot be
 * adopted: the point of the search is to stop trading what only worked in the past.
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
    AdoptedStrategy saved = adopted.save(userId, searchId, candidate, now);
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
  public Optional<AdoptedStrategy> forSignals(String symbol, TradingStyle style) {
    return adopted.newestActive(symbol, style);
  }

  /**
   * Maps a search result to the shared adopted-strategy shape.
   *
   * @param id adoption id
   * @param c the strategy
   * @param adoptedAt when
   * @return the adopted strategy
   */
  static AdoptedStrategy toAdopted(long id, CandidateResult c, Instant adoptedAt) {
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
        adoptedAt);
  }
}
