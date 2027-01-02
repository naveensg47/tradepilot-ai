package ai.tradepilot.signal.basis;

import ai.tradepilot.analysis.judge.SetupType;
import ai.tradepilot.common.strategy.SetupFamily;

/**
 * The plain name of a strategy and what it means in one sentence, for the screens and the phone
 * alerts (ADR-0129). One place holds the words, so every screen calls the same trade the same
 * thing. Both switches are exhaustive: a new setup cannot be added without a name.
 *
 * @param name a few everyday words, for example "Break and retest"
 * @param meaning what the strategy waits for, in one sentence, for buys and sells alike
 */
public record StrategyName(String name, String meaning) {

  /**
   * The name of a setup the AI recognised.
   *
   * @param type the setup type stored with the trade
   * @return its name, or {@code null} for {@link SetupType#NONE}
   */
  public static StrategyName of(SetupType type) {
    return switch (type) {
      case TREND_PULLBACK ->
          new StrategyName(
              "Pullback in a trend",
              "The market is trending, moves back a little, then carries on the same way.");
      case BREAKOUT ->
          new StrategyName(
              "Breakout", "Price pushes through a key level or out of its range and keeps going.");
      case RANGE_REVERSAL ->
          new StrategyName(
              "Turn at the range edge",
              "Price moves sideways, reaches the edge of that range and turns back.");
      case MOMENTUM_CONTINUATION ->
          new StrategyName(
              "Strong move carrying on",
              "A strong move is under way and continues without a pause.");
      case LIQUIDITY_SWEEP ->
          new StrategyName(
              "Failed stop hunt",
              "Price runs just past a key level, takes the stop-losses there and turns back.");
      case BREAK_RETEST ->
          new StrategyName(
              "Break and retest",
              "Price breaks a key level, comes back to it, and the level holds from the other"
                  + " side.");
      case OPENING_BREAKOUT ->
          new StrategyName(
              "Market open breakout",
              "Price breaks out of its first range after the London or New York open.");
      case OPENING_FAKEOUT ->
          new StrategyName(
              "Market open fake-out",
              "Price pokes out of its first range after the London or New York open and comes"
                  + " straight back.");
      case NEWS_FOLLOW_THROUGH ->
          new StrategyName(
              "News follow-through",
              "After big news settles, price carries on beyond its first jump.");
      case NEWS_REVERSAL ->
          new StrategyName(
              "News reversal", "After big news, price gives back its first jump and turns around.");
      case MULTI_DAY_BREAKOUT ->
          new StrategyName(
              "5-day breakout",
              "Price closes beyond its 5-day high or low with the bigger trend, and the move is"
                  + " ridden for a few days.");
      case RANGE_TRIAL ->
          new StrategyName(
              "Sideways trial",
              "The market moves sideways, price stretches toward the edge of its 4-day range, and"
                  + " the trade aims back across it. On trial with the smallest size.");
      case NEWS_FIRST_MOVE ->
          new StrategyName(
              "News first move",
              "Gold jumps in the first 5 seconds after Fed, inflation or jobs news, and the trade"
                  + " goes with it. It ends after 2 hours at the latest.");
      case GOLD_NIGHT_RETURN ->
          new StrategyName(
              "Gold night return",
              "Gold drifts while the world's gold market pauses for an hour, and the trade goes back"
                  + " the other way as it opens again. It ends after 35 minutes at the latest.");
      case NONE -> null;
    };
  }

  /**
   * The name of an adopted strategy's kind, the same words as on the Strategies page.
   *
   * @param family the kind of strategy
   * @return its name
   */
  public static StrategyName of(SetupFamily family) {
    return switch (family) {
      case TREND_PULLBACK -> of(SetupType.TREND_PULLBACK);
      case BREAKOUT -> of(SetupType.BREAKOUT);
      case EMA_CROSS ->
          new StrategyName(
              "Trend turn", "The short-term average price crosses the longer-term one.");
      case MEAN_REVERSION ->
          new StrategyName(
              "Bounce from an extreme", "Price has run too far one way and starts to come back.");
      case SWEEP_RECLAIM -> of(SetupType.LIQUIDITY_SWEEP);
      case TREND_DIP ->
          new StrategyName(
              "Shallow dip in a trend", "The trend pauses briefly, then picks up speed again.");
    };
  }
}
