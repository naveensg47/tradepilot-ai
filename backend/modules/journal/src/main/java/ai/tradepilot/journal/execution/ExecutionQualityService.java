package ai.tradepilot.journal.execution;

import ai.tradepilot.journal.performance.PerformanceService.Period;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Builds the execution quality report for an account (ADR-0063, Phase A). */
@Service
public class ExecutionQualityService {

  private static final Logger log = LoggerFactory.getLogger(ExecutionQualityService.class);

  private final ExecutionSource source;
  private final Clock clock;

  /**
   * @param source the account's orders
   * @param clock time source
   */
  public ExecutionQualityService(ExecutionSource source, Clock clock) {
    this.source = source;
    this.clock = clock;
  }

  /**
   * The report for a period.
   *
   * @param userId account
   * @param period which period
   * @return the report
   */
  public ExecutionQualityReport report(UUID userId, Period period) {
    Instant since = period.since(clock.instant());
    List<ExecutionTrade> trades = source.trades(userId, since);
    ExecutionQualityReport report =
        ExecutionQualityCalculator.compute(
            since, trades, source.mode(userId), source.filledFromEarlier(userId, since));
    log.debug(
        "Execution report for {} since {}: {} sent, {} filled, {} unfilled, fill rate {}%",
        userId, since, report.sent(), report.filled(), report.unfilled(), report.fillRatePct());
    return report;
  }
}
