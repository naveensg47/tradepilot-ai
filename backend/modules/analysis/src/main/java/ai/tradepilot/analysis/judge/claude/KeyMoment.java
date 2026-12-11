package ai.tradepilot.analysis.judge.claude;

import ai.tradepilot.analysis.judge.SetupRequest;
import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.UpcomingEvent;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Tells whether a read falls on a key moment, where a stronger model is worth its price (ADR-0045):
 *
 * <ul>
 *   <li><b>News</b>: a scheduled high-impact event (Fed, jobs, inflation...) within the news window
 *       before or after now;
 *   <li><b>Breakout</b>: the code's candidate is a breakout, or the last candle is at least {@code
 *       bigCandleAtr} average ranges tall.
 * </ul>
 *
 * <p>Pure logic, no I/O.
 */
final class KeyMoment {

  private static final DateTimeFormatter TIME =
      DateTimeFormatter.ofPattern("HH:mm 'UTC'", Locale.ROOT).withZone(ZoneOffset.UTC);

  private KeyMoment() {}

  /**
   * Why this read is a key moment, if it is.
   *
   * @param request the read
   * @param now the time of the read
   * @param settings the news window and big-candle size
   * @return the reason in words, or empty for a routine read
   */
  static Optional<String> of(SetupRequest request, Instant now, StrongModelSettings settings) {
    if (request.news() != null && request.news().upcomingEvents() != null) {
      Duration window = settings.newsWindow();
      for (UpcomingEvent e : request.news().upcomingEvents()) {
        if (e.eventTime() != null
            && !e.eventTime().isBefore(now.minus(window))
            && !e.eventTime().isAfter(now.plus(window))) {
          return Optional.of("news: %s at %s".formatted(e.title(), TIME.format(e.eventTime())));
        }
      }
    }
    if (request.candidate() != null && request.candidate().setupType() == SetupType.BREAKOUT) {
      return Optional.of("breakout setup");
    }
    List<Candle> candles = request.recentCandles();
    double atr = request.indicators() == null ? 0 : request.indicators().atr14();
    if (candles != null && !candles.isEmpty() && atr > 0) {
      Candle last = candles.getLast();
      double range = last.high().subtract(last.low()).doubleValue();
      if (range >= settings.bigCandleAtr() * atr) {
        return Optional.of(
            String.format(Locale.ROOT, "big candle: %.1f average ranges", range / atr));
      }
    }
    return Optional.empty();
  }
}
