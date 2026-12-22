package ai.tradepilot.signal.levelcalls;

import ai.tradepilot.analysis.levels.LevelBehaviour;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.CandleRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;

/**
 * The AI's level calls and how they turned out (ADR-0122), for the instrument page and for the AI's
 * own next read. Results are worked out from the stored 5 minute candles on demand, so nothing
 * extra is stored and a changed scoring rule applies to old calls too.
 */
@Service
public class LevelCallService {

  private static final Timeframe SCORED_ON = Timeframe.M5;

  private final LevelCallRepository calls;
  private final CandleRepository candles;
  private final LevelOutlookSettings settings;
  private final Clock clock;

  /**
   * @param calls the stored calls
   * @param candles stored candles
   * @param settings how many days count
   * @param clock time source
   */
  public LevelCallService(
      LevelCallRepository calls,
      CandleRepository candles,
      LevelOutlookSettings settings,
      Clock clock) {
    this.calls = calls;
    this.candles = candles;
    this.settings = settings;
    this.clock = clock;
  }

  /** How many days of calls are scored. */
  public int days() {
    return settings.scoreDays();
  }

  /**
   * The recent calls on one instrument with their results.
   *
   * @param symbol instrument
   * @return the counted calls, oldest first
   */
  public List<ScoredLevelCall> recent(String symbol) {
    Instant now = clock.instant();
    List<MadeLevelCall> made =
        calls.findSince(symbol, now.minus(Duration.ofDays(settings.scoreDays())));
    if (made.isEmpty()) {
      return List.of();
    }
    List<Candle> after =
        candles.findRange(symbol, SCORED_ON, SCORED_ON.floor(made.getFirst().madeAt()), now);
    return LevelCallScorer.score(made, after);
  }

  /**
   * The record as plain lines for the AI's next read.
   *
   * @param symbol instrument
   * @return the lines, or an empty string before any call is decided
   */
  public String describe(String symbol) {
    return describe(recent(symbol), settings.scoreDays());
  }

  /** Writes the record (pure, for tests). */
  static String describe(List<ScoredLevelCall> scored, int days) {
    List<ScoredLevelCall> decided = scored.stream().filter(s -> s.result().decided()).toList();
    if (decided.isEmpty()) {
      return "";
    }
    StringBuilder text = new StringBuilder(256);
    text.append(
        String.format(
            Locale.ROOT,
            "Your level calls, last %d days: %d of %d right (guessing gives about half)",
            days,
            right(decided),
            decided.size()));
    for (LevelBehaviour b : LevelBehaviour.values()) {
      List<ScoredLevelCall> kind =
          decided.stream().filter(s -> s.made().call().expect() == b).toList();
      if (!kind.isEmpty()) {
        text.append(
            String.format(Locale.ROOT, "; %s %d of %d", b.name(), right(kind), kind.size()));
      }
    }
    return text.append('\n').toString();
  }

  /** How many calls were right. */
  private static long right(List<ScoredLevelCall> decided) {
    return decided.stream().filter(s -> s.result() == LevelCallResult.RIGHT).count();
  }
}
