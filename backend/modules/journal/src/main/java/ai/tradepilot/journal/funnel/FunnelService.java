package ai.tradepilot.journal.funnel;

import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.journal.funnel.OpportunityFunnel.Step;
import ai.tradepilot.journal.performance.PerformanceService.Period;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Builds the opportunity funnel for an account (ADR-0063, Phase A). */
@Service
public class FunnelService {

  private static final Logger log = LoggerFactory.getLogger(FunnelService.class);

  /** Reasons listed under read skips and vetoes. */
  static final int TOP_REASONS = 8;

  private final FunnelSource source;
  private final Clock clock;

  /**
   * @param source the counts
   * @param clock time source
   */
  public FunnelService(FunnelSource source, Clock clock) {
    this.source = source;
    this.clock = clock;
  }

  /**
   * The funnel for a period. "All time" counts from the first stored row.
   *
   * @param userId account
   * @param venue which Delta account's orders, fills and wins (ADR-0153)
   * @param period which period
   * @return the funnel
   */
  public OpportunityFunnel funnel(UUID userId, ExchangeVenue venue, Period period) {
    Instant start = period.since(clock.instant());
    Instant since = start == null ? Instant.EPOCH : start;
    List<Step> steps = new ArrayList<>();
    for (FunnelStep step : FunnelStep.values()) {
      Map<String, Integer> bySymbol = source.countBySymbol(step, userId, venue, since);
      int total = bySymbol.values().stream().mapToInt(Integer::intValue).sum();
      steps.add(new Step(step.name(), step.label(), total, bySymbol));
    }
    OpportunityFunnel funnel =
        new OpportunityFunnel(
            start,
            steps,
            source.ideaEnds(since),
            source.firedButSkipped(since),
            source.readSkips(since, TOP_REASONS),
            source.vetoes(userId, since, TOP_REASONS));
    log.debug(
        "Funnel for {} since {}: {}",
        userId,
        since,
        steps.stream().map(s -> s.key() + "=" + s.total()).toList());
    return funnel;
  }
}
