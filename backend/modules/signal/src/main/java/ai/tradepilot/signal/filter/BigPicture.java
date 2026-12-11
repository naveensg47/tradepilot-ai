package ai.tradepilot.signal.filter;

import ai.tradepilot.common.domain.Direction;
import java.util.List;
import java.util.stream.Collectors;

/**
 * The bigger trend around a trade (ADR-0033): the 1 hour and 4 hour trends and what they add up to.
 * Up only when every size is up, down only when every size is down, mixed otherwise. Stored with
 * each decision ({@code analysis_run.big_picture}) and shown as the "Big picture" badge.
 *
 * @param overall what the sizes add up to
 * @param frames one reading per candle size, smallest first
 */
public record BigPicture(Trend overall, List<FrameTrend> frames) {

  /** Copies the list. */
  public BigPicture {
    frames = frames == null ? List.of() : List.copyOf(frames);
    if (overall == null) {
      overall = Trend.MIXED;
    }
  }

  /**
   * Combines readings: up or down only when all agree.
   *
   * @param frames one reading per candle size
   * @return the big picture
   */
  public static BigPicture of(List<FrameTrend> frames) {
    if (frames.isEmpty()) {
      return new BigPicture(Trend.MIXED, frames);
    }
    Trend first = frames.getFirst().trend();
    boolean allSame = frames.stream().allMatch(f -> f.trend() == first);
    return new BigPicture(allSame ? first : Trend.MIXED, frames);
  }

  /**
   * Tells whether a trade in {@code direction} goes with the big picture: a long needs it up, a
   * short needs it down; mixed agrees with neither.
   *
   * @param direction the trade's direction
   * @return {@code true} when the trade follows the bigger trend
   */
  public boolean agrees(Direction direction) {
    return direction == Direction.LONG ? overall == Trend.UP : overall == Trend.DOWN;
  }

  /**
   * The readings in one line, for example {@code 1h up, 4h down}.
   *
   * @return the line
   */
  public String plain() {
    return frames.stream().map(FrameTrend::plain).collect(Collectors.joining(", "));
  }
}
