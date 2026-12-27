package ai.tradepilot.journal.performance;

import ai.tradepilot.common.exchange.ExchangeVenue;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/** Builds the performance report and the go-live readiness for an account (ADR-0055). */
@Service
public class PerformanceService {

  private static final Logger log = LoggerFactory.getLogger(PerformanceService.class);

  /**
   * The report periods the Reports page offers. A period is a number of whole calendar days in
   * India, today included, the same days as the date filters of the lists (ADR-0117). It used to be
   * a rolling number of hours, so "7 days" on Reports and on Trades could count different trades
   * (ADR-0164).
   */
  public enum Period {
    /** Today and the 6 days before. */
    WEEK(7),
    /** Today and the 29 days before. */
    MONTH(30),
    /** Today and the 89 days before. */
    QUARTER(90),
    /** Since the first trade. */
    ALL(null);

    /** The trader's calendar day, as in the date filters and the day replay. */
    private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    private final Integer days;

    Period(Integer days) {
      this.days = days;
    }

    /**
     * Returns the start of the period ending at {@code now}, or null for all time.
     *
     * @param now the end of the period
     * @return midnight in India at the start of its first day, or {@code null}
     */
    public Instant since(Instant now) {
      return days == null
          ? null
          : LocalDate.ofInstant(now, INDIA).minusDays(days - 1L).atStartOfDay(INDIA).toInstant();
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
