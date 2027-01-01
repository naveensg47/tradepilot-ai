package ai.tradepilot.backtest.pastday;

import ai.tradepilot.backtest.research.history.HistoryBackfill;
import ai.tradepilot.backtest.research.history.ResearchCandleRepository;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.HardDay;
import ai.tradepilot.common.domain.Timeframe;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.springframework.stereotype.Component;

/**
 * Measures how far a futures market moved on each past day (ADR-0204). Made from hourly candles,
 * because the exchange's daily candles start at 5:30 in India and would split a crash in two.
 */
@Component
class HardDayFinder {

  /** The first days of a market's history: too little came before them to trade them. */
  private static final int TOO_EARLY_DAYS = 31;

  private final HistoryBackfill backfill;
  private final ResearchCandleRepository candles;
  private final Clock clock;

  /** Measured days and the day they were measured on. */
  private record Measured(LocalDate on, List<HardDay> days) {}

  private final Map<String, Measured> measured = new HashMap<>();

  /**
   * @param backfill downloads missing candles
   * @param candles stored research candles
   * @param clock time source
   */
  HardDayFinder(HistoryBackfill backfill, ResearchCandleRepository candles, Clock clock) {
    this.backfill = backfill;
    this.candles = candles;
    this.clock = clock;
  }

  /**
   * Every past day with its move. Measured once a day.
   *
   * @param symbol the market
   * @param back how many days back
   * @param zone where a day starts at midnight
   * @return the days, oldest first
   */
  List<HardDay> days(String symbol, int back, ZoneId zone) {
    Instant now = clock.instant();
    LocalDate today = now.atZone(zone).toLocalDate();
    synchronized (measured) {
      Measured known = measured.get(symbol);
      if (known == null || !known.on().equals(today)) {
        backfill.ensure(symbol, Timeframe.H1, back, 0, line -> {});
        List<Candle> hours =
            candles.findRange(symbol, Timeframe.H1, now.minus(Duration.ofDays(back)), now);
        known = new Measured(today, measure(hours, today, zone));
        measured.put(symbol, known);
      }
      return known.days();
    }
  }

  /** Joins hours into days and measures each against the one before. */
  static List<HardDay> measure(List<Candle> hours, LocalDate today, ZoneId zone) {
    TreeMap<LocalDate, double[]> days = new TreeMap<>();
    for (Candle c : hours) {
      double high = c.high().doubleValue();
      double low = c.low().doubleValue();
      double close = c.close().doubleValue();
      days.merge(
          c.openTime().atZone(zone).toLocalDate(),
          new double[] {high, low, close},
          (a, b) -> new double[] {Math.max(a[0], b[0]), Math.min(a[1], b[1]), b[2]});
    }
    if (days.isEmpty()) {
      return List.of();
    }
    LocalDate first = days.firstKey().plusDays(TOO_EARLY_DAYS);
    List<HardDay> out = new ArrayList<>();
    Double before = null;
    for (Map.Entry<LocalDate, double[]> e : days.entrySet()) {
      double[] d = e.getValue();
      if (before != null && !e.getKey().isBefore(first) && e.getKey().isBefore(today)) {
        out.add(HardDay.of(e.getKey(), before, d[0], d[1], d[2], null));
      }
      before = d[2];
    }
    return out;
  }
}
