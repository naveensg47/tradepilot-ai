package ai.tradepilot.journal.trace;

import ai.tradepilot.journal.trace.CloseTraceSource.CloseRow;
import ai.tradepilot.journal.trace.CloseTraceSource.IdeaRow;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Builds the close trace for an account (R11): the newest candle closes and, for each, where its
 * read and every trade-map idea it armed ended, with reason codes and times. It only reads, so it
 * cannot change the autopilot's cadence.
 */
@Service
public class CloseTraceService {

  private static final Logger log = LoggerFactory.getLogger(CloseTraceService.class);

  /** Longest look back, in hours. */
  public static final int MAX_HOURS = 72;

  /** Most closes in one trace. */
  public static final int MAX_CLOSES = 300;

  private final CloseTraceSource source;
  private final Clock clock;

  /**
   * @param source stored rows
   * @param clock time source
   */
  public CloseTraceService(CloseTraceSource source, Clock clock) {
    this.source = source;
    this.clock = clock;
  }

  /**
   * The traces of the last hours, newest close first.
   *
   * @param userId account whose checks and orders are followed
   * @param symbol instrument, or {@code null} for all
   * @param hours 1 to {@value #MAX_HOURS}
   * @return the traces, at most {@value #MAX_CLOSES}
   * @throws IllegalArgumentException for hours out of range
   */
  public List<CloseTrace> lastHours(UUID userId, String symbol, int hours) {
    if (hours < 1 || hours > MAX_HOURS) {
      throw new IllegalArgumentException("hours must be between 1 and " + MAX_HOURS);
    }
    Instant since = clock.instant().minus(Duration.ofHours(hours));
    List<CloseRow> closes = source.closes(symbol, since, MAX_CLOSES);
    List<Long> closeIds = closes.stream().map(CloseRow::id).toList();
    List<IdeaRow> ideas = source.ideas(closeIds);
    List<Long> firedIds =
        ideas.stream().map(IdeaRow::firedDecisionId).filter(Objects::nonNull).toList();
    List<Long> decisionIds = new ArrayList<>(closeIds);
    decisionIds.addAll(firedIds);
    List<CloseTrace> traces =
        CloseTraceAssembler.assemble(
            closes,
            ideas,
            source.fired(firedIds),
            source.checks(userId, decisionIds),
            source.trades(userId, decisionIds));
    log.debug(
        "Close trace for {} ({}h, {}): {} close(s), {} idea(s)",
        userId,
        hours,
        symbol == null ? "all" : symbol,
        traces.size(),
        ideas.size());
    return traces;
  }
}
