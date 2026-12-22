package ai.tradepilot.api.market;

import ai.tradepilot.common.domain.TimeRange;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** Turns the optional {@code from} and {@code to} request parameters into a {@link TimeRange}. */
public final class TimeRanges {

  private TimeRanges() {}

  /**
   * Builds the range a list is filtered by (ADR-0117).
   *
   * @param from earliest moment, inclusive, or {@code null}
   * @param to first moment after the range, or {@code null}
   * @return the range; {@link TimeRange#ANY} when neither is given
   * @throws ResponseStatusException 400 when {@code from} is not before {@code to}
   */
  public static TimeRange of(Instant from, Instant to) {
    try {
      return from == null && to == null ? TimeRange.ANY : new TimeRange(from, to);
    } catch (IllegalArgumentException e) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
    }
  }
}
