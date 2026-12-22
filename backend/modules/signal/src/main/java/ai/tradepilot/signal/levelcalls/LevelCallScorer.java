package ai.tradepilot.signal.levelcalls;

import ai.tradepilot.analysis.levels.LevelCall;
import ai.tradepilot.common.domain.Candle;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

/**
 * Scores level calls against the candles that followed (ADR-0122). Pure logic.
 *
 * <p>A call is right when price, after reaching the level, gets to the target before it goes the
 * same distance the other way. Both distances are equal, so guessing scores about 50%: only a
 * clearly better record says the AI reads levels well. When one candle covers both, the call counts
 * as wrong.
 */
public final class LevelCallScorer {

  /** Price must reach the level within this time. */
  static final Duration REACH_WITHIN = Duration.ofHours(12);

  /** After reaching it, the call must be decided within this time. */
  static final Duration DECIDE_WITHIN = Duration.ofHours(24);

  /** Calls whose levels are closer than this share of the price are about the same level. */
  static final double SAME_LEVEL = 0.001;

  private LevelCallScorer() {}

  /**
   * Scores calls on one instrument. The AI repeats a level on every read; a repeat of a call that
   * is still open is not counted again, and a changed mind before price reaches the level replaces
   * the earlier call.
   *
   * @param calls the calls, oldest first
   * @param candles closed candles from the first call on, oldest first
   * @return the counted calls, oldest first
   */
  public static List<ScoredLevelCall> score(List<MadeLevelCall> calls, List<Candle> candles) {
    List<ScoredLevelCall> kept = new ArrayList<>();
    for (MadeLevelCall made : calls) {
      boolean repeat = false;
      for (int i = kept.size() - 1; i >= 0 && !repeat; i--) {
        ScoredLevelCall earlier = kept.get(i);
        LevelCall before = earlier.made().call();
        if (!sameLevel(before, made.call())
            || (earlier.settledAt() != null && !earlier.settledAt().isAfter(made.madeAt()))) {
          continue;
        }
        if (before.expect() != made.call().expect()
            && !reachedBy(earlier.made(), candles, made.madeAt())) {
          kept.remove(i);
        } else {
          repeat = true;
        }
      }
      if (!repeat) {
        kept.add(scoreOne(made, candles));
      }
    }
    return List.copyOf(kept);
  }

  /** Follows one call through the candles. */
  static ScoredLevelCall scoreOne(MadeLevelCall made, List<Candle> candles) {
    LevelCall call = made.call();
    int up = call.fromBelow() ? 1 : -1;
    int toTarget = call.target() > call.level() ? 1 : -1;
    Instant reachedAt = null;
    for (Candle c : candles) {
      if (c.openTime().isBefore(made.madeAt())) {
        continue;
      }
      double high = c.high().doubleValue();
      double low = c.low().doubleValue();
      boolean touching = false;
      if (reachedAt == null) {
        if (!c.openTime().isBefore(made.madeAt().plus(REACH_WITHIN))) {
          return new ScoredLevelCall(
              made, LevelCallResult.NOT_TESTED, made.madeAt().plus(REACH_WITHIN));
        }
        if (up > 0 ? high < call.level() : low > call.level()) {
          continue;
        }
        reachedAt = c.openTime();
        touching = true;
      } else if (!c.openTime().isBefore(reachedAt.plus(DECIDE_WITHIN))) {
        return new ScoredLevelCall(made, LevelCallResult.NOT_TESTED, reachedAt.plus(DECIDE_WITHIN));
      }
      double beyond = up > 0 ? high - call.level() : call.level() - low;
      double back = up > 0 ? call.level() - low : high - call.level();
      if (touching) {
        back = 0; // this candle came from that side, so its near end may be older than the touch
      }
      boolean hitTarget = (toTarget == up ? beyond : back) >= call.points();
      boolean hitOther = (toTarget == up ? back : beyond) >= call.points();
      if (hitTarget || hitOther) {
        return new ScoredLevelCall(
            made, hitOther ? LevelCallResult.WRONG : LevelCallResult.RIGHT, c.closeTime());
      }
    }
    return new ScoredLevelCall(
        made, reachedAt == null ? LevelCallResult.WAITING : LevelCallResult.AT_LEVEL, null);
  }

  /** {@code true} when price touched the call's level between the call and {@code until}. */
  private static boolean reachedBy(MadeLevelCall made, List<Candle> candles, Instant until) {
    LevelCall call = made.call();
    return candles.stream()
        .filter(c -> !c.openTime().isBefore(made.madeAt()) && c.openTime().isBefore(until))
        .anyMatch(c ->
            call.fromBelow()
                ? c.high().doubleValue() >= call.level()
                : c.low().doubleValue() <= call.level());
  }

  /** The same side of about the same price. */
  private static boolean sameLevel(LevelCall a, LevelCall b) {
    return a.fromBelow() == b.fromBelow()
        && Math.abs(a.level() - b.level()) <= SAME_LEVEL * b.level();
  }
}
