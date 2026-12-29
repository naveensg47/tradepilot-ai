package ai.tradepilot.backtest.forward;

import java.sql.Timestamp;
import java.time.Clock;
import java.time.Instant;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Observe overdue five-minute slots even when the web terminal is closed. No execution authority.
 */
@Service
class CycleMonitor {
  private final JdbcClient db;
  private final Clock clock;
  private final AuditSchedule schedule;
  private final ForwardSettings settings;
  private final Map<String, Long> checked = new ConcurrentHashMap<>();

  CycleMonitor(JdbcClient db, AuditSchedule schedule, Clock clock, ForwardSettings settings) {
    this.db = db;
    this.clock = clock;
    this.schedule = schedule;
    this.settings = settings;
  }

  /** Check each instrument independently so an unavailable market cannot hide another. */
  @Scheduled(initialDelay = 60000, fixedDelay = 60000)
  public void monitor() {
    if (!settings.enabled()) return;
    long close = clock.instant().getEpochSecond() / 300 * 300 - 300;
    for (String symbol : settings.symbols()) {
      if (!settings.accepts(symbol) || checked.getOrDefault(symbol, -1L) == close) continue;
      try {
        if (close <= schedule.requiredAfter(symbol)) continue;
        var at = Instant.ofEpochSecond(close - 300);
        String result =
            db.sql(
                    """
                    SELECT CASE WHEN NOT EXISTS(SELECT FROM candle WHERE symbol=? AND timeframe='5m' AND open_time=?) THEN 'NO_BAR'
                    WHEN NOT EXISTS(SELECT FROM analysis_run a WHERE a.symbol=? AND a.timeframe='5m' AND a.candle_open_time=?
                    AND a.decided_at>=? AND a.decided_at<? AND a.skip_reason IS DISTINCT FROM 'LATE_CLOSE'
                    AND NOT EXISTS(SELECT FROM ready_trade r WHERE r.fired_decision_id=a.id)) THEN 'NO_TIMELY_READ'
                    ELSE 'RECORDED' END
                    """)
                .params(
                    symbol,
                    Timestamp.from(at),
                    symbol,
                    Timestamp.from(at),
                    Timestamp.from(at.plusSeconds(300)),
                    Timestamp.from(at.plusSeconds(600)))
                .query(String.class)
                .single();
        checked.put(symbol, close);
        if (!"RECORDED".equals(result))
          LoggerFactory.getLogger(CycleMonitor.class)
              .warn(
                  "Analysis coverage {} close={} state={}",
                  symbol,
                  Instant.ofEpochSecond(close),
                  result);
      } catch (RuntimeException failure) {
        LoggerFactory.getLogger(CycleMonitor.class)
            .warn("Could not check analysis coverage for {}", symbol, failure);
      }
    }
  }
}
