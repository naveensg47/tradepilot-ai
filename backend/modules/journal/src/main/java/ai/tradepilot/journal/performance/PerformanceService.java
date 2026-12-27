package ai.tradepilot.journal.performance;

import ai.tradepilot.common.exchange.ExchangeVenue;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Builds the performance report and the go-live readiness for an account (ADR-0055). */
@Service
public class PerformanceService {

  private static final Logger log = LoggerFactory.getLogger(PerformanceService.class);

  /** The report periods the Reports page offers. */
  public enum Period {
    /** Last 7 days. */
    WEEK(Duration.ofDays(7)),
    /** Last 30 days. */
    MONTH(Duration.ofDays(30)),
    /** Last 90 days. */
    QUARTER(Duration.ofDays(90)),
    /** Since the first trade. */
    ALL(null);

    private final Duration length;

    Period(Duration length) {
      this.length = length;
    }

    /**
     * Returns the start of the period ending at {@code now}, or null for all time.
     *
     * @param now the end of the period
     * @return the start, or {@code null}
     */
    public Instant since(Instant now) {
      return length == null ? null : now.minus(length);
    }
  }

  private final PerformanceSource source;
  private final GoLiveProperties settings;
  private final Clock clock;

  /**
   * @param source closed trades and the discipline record
   * @param settings go-live thresholds
   * @param clock time source
   */
  public PerformanceService(PerformanceSource source, GoLiveProperties settings, Clock clock) {
    this.source = source;
    this.settings = settings;
    this.clock = clock;
  }

  /**
   * The performance report for a period, for one Delta account: demo and real money are never added
   * together (ADR-0153).
   *
   * @param userId account id
   * @param venue which Delta account's trades (ADR-0153)
   * @param period which period
   * @return the report
   */
  public PerformanceReport report(UUID userId, ExchangeVenue venue, Period period) {
    return report(userId, venue, period.since(clock.instant()));
  }

  /**
   * Whether the autopilot is ready for real money. Always judged on testnet trades only, whichever
   * account is in use: a real-money trade cannot prove that real money was earned (ADR-0153).
   *
   * @param userId account id
   * @return every check with its result
   */
  public GoLiveReadiness readiness(UUID userId) {
    Instant now = clock.instant();
    GoLiveReadiness readiness =
        GoLiveGate.evaluate(
            report(userId, ExchangeVenue.TESTNET, (Instant) null),
            report(userId, ExchangeVenue.TESTNET, now.minus(settings.cleanOperationsFor())),
            source.firstTradeOpenedAt(userId, ExchangeVenue.TESTNET).orElse(null),
            settings,
            now);
    log.debug("Go-live readiness for user {}: ready={}", userId, readiness.ready());
    return readiness;
  }

  /** Reads and computes one report. */
  private PerformanceReport report(UUID userId, ExchangeVenue venue, Instant since) {
    return PerformanceCalculator.compute(
        since,
        source.closedTrades(userId, venue, since),
        source.discipline(userId, venue, since),
        source.mode(userId));
  }
}
