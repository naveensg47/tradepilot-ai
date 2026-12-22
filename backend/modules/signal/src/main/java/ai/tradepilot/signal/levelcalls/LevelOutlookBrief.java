package ai.tradepilot.signal.levelcalls;

import ai.tradepilot.analysis.levels.LevelHabits;
import ai.tradepilot.analysis.levels.LevelOutlook;
import ai.tradepilot.analysis.levels.LevelReader;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.CandleRepository;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Writes the level part of the AI's read (ADR-0122): the levels ahead with their history, state and
 * room, how this market really behaves at levels, and how the AI's own recent calls went. Any
 * failure leaves the part out, so a read never fails because of it.
 */
@Component
public class LevelOutlookBrief {

  private static final Logger log = LoggerFactory.getLogger(LevelOutlookBrief.class);
  private static final Timeframe QUARTER = Timeframe.M15;
  private static final int CANDLES_PER_DAY = 96;

  /** Ten days of levels plus the days the trend averages need. */
  static final int OUTLOOK_DAYS = 20;

  private final LevelReader reader;
  private final CandleRepository candles;
  private final LevelCallService calls;
  private final LevelOutlookSettings settings;
  private final Map<String, Counted> habits = new ConcurrentHashMap<>();

  /** Habits with the moment they were counted for. */
  private record Counted(Instant at, LevelHabits habits) {}

  /**
   * @param reader reads levels from candles
   * @param candles stored candles
   * @param calls the AI's own level calls
   * @param settings switches and lengths
   */
  public LevelOutlookBrief(
      LevelReader reader,
      CandleRepository candles,
      LevelCallService calls,
      LevelOutlookSettings settings) {
    this.reader = reader;
    this.candles = candles;
    this.calls = calls;
    this.settings = settings;
  }

  /**
   * The level part for one read.
   *
   * @param symbol instrument
   * @param at close time of the candle read; only candles closed by then count
   * @param price the price now
   * @return the lines, or an empty string when switched off or without enough candles
   */
  public String describe(String symbol, Instant at, double price) {
    if (!settings.enabled()) {
      return "";
    }
    try {
      List<Candle> recent = load(symbol, at, OUTLOOK_DAYS);
      List<LevelOutlook> levels = reader.around(recent, price);
      if (levels.isEmpty()) {
        return "";
      }
      StringBuilder text = new StringBuilder(1024).append("Levels ahead:\n");
      levels.forEach(l -> text.append(l.describe(price)));
      text.append(habitsOf(symbol, at).describe(reader.hourlyRange(recent)));
      return text.append(record(symbol)).toString();
    } catch (RuntimeException e) {
      log.warn("{} level outlook unavailable for the AI: {}", symbol, e.getMessage());
      return "";
    }
  }

  /** The AI's own record; a failure to read it must not hide the levels. */
  private String record(String symbol) {
    try {
      return calls.describe(symbol);
    } catch (RuntimeException e) {
      log.warn("{} level call record unavailable: {}", symbol, e.getMessage());
      return "";
    }
  }

  /** The habits, counted again once they are older than {@code habitsEvery}. */
  private LevelHabits habitsOf(String symbol, Instant at) {
    return habits
        .compute(
            symbol,
            (s, known) -> {
              if (known != null
                  && Duration.between(known.at(), at).abs().compareTo(settings.habitsEvery()) < 0) {
                return known;
              }
              LevelHabits counted = reader.habits(load(s, at, settings.habitDays()));
              log.info("{} level habits counted: {}", s, counted);
              return new Counted(at, counted);
            })
        .habits();
  }

  /** The 15 minute candles closed by a moment. */
  private List<Candle> load(String symbol, Instant at, int days) {
    return candles.findLatest(symbol, QUARTER, QUARTER.floor(at), days * CANDLES_PER_DAY);
  }
}
