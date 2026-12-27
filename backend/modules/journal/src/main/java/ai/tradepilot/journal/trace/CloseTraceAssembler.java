package ai.tradepilot.journal.trace;

import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.journal.trace.CloseTrace.Path;
import ai.tradepilot.journal.trace.CloseTraceSource.CheckRow;
import ai.tradepilot.journal.trace.CloseTraceSource.CloseRow;
import ai.tradepilot.journal.trace.CloseTraceSource.FiredRow;
import ai.tradepilot.journal.trace.CloseTraceSource.IdeaRow;
import ai.tradepilot.journal.trace.CloseTraceSource.TradeRow;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Turns stored rows into close traces (R11), as a pure function: same rows, same traces. Each close
 * gets one path for its own read and one per trade-map idea it armed, each ending in one {@link
 * CloseStage} with its reason and time.
 */
public final class CloseTraceAssembler {

  /** Skip reasons that mean the close was not read by the AI (code rules or no data). */
  static final Set<String> NOT_READ =
      Set.of(
          "MARKET_CLOSED",
          "MARKET_QUIET",
          "INSUFFICIENT_HISTORY",
          "REGIME_CHAOTIC",
          "NO_CODE_SETUP",
          "BIG_PICTURE_DISAGREES",
          "PLAYBOOK_STANDS_ASIDE",
          "INSTRUMENT_UNAVAILABLE",
          "LATE_CLOSE",
          "MARKET_TAKEN",
          "ON_TRIAL");

  /** Skip reason of a read that got no AI answer. */
  static final String READ_FAILED = "AI_UNAVAILABLE";

  /** Trade statuses of an entry that ended without a fill. */
  private static final Set<String> NOT_FILLED = Set.of("EXPIRED", "CANCELLED");

  /** Not instantiable. */
  private CloseTraceAssembler() {}

  /**
   * Builds the traces.
   *
   * @param closes the reads, newest first
   * @param ideas ideas armed by them
   * @param fired decisions made when ideas fired, by id
   * @param checks the account's checks, by decision id
   * @param trades the account's orders, by decision id
   * @return one trace per close, in the order given
   */
  public static List<CloseTrace> assemble(
      List<CloseRow> closes,
      List<IdeaRow> ideas,
      Map<Long, FiredRow> fired,
      Map<Long, CheckRow> checks,
      Map<Long, TradeRow> trades) {
    List<CloseTrace> out = new ArrayList<>(closes.size());
    for (CloseRow c : closes) {
      Instant closedAt = c.candleOpen().plus(duration(c.timeframe()));
      List<Path> paths = new ArrayList<>();
      paths.add(readPath(c, closedAt, checks, trades));
      for (IdeaRow idea : ideas) {
        if (idea.sourceDecisionId() == c.id()) {
          paths.add(ideaPath(idea, closedAt, fired, checks, trades));
        }
      }
      out.add(
          new CloseTrace(
              c.id(),
              c.symbol(),
              c.timeframe(),
              closedAt,
              c.decidedAt(),
              Duration.between(closedAt, c.decidedAt()).toSeconds(),
              c.aiLatencyMs(),
              "SIGNAL".equals(c.outcome()) ? "SIGNAL" : c.skipReason(),
              c.skipDetail(),
              paths));
    }
    return out;
  }

  /** The close's own read: a skip ends here; a signal goes on to the check and the order. */
  private static Path readPath(
      CloseRow c, Instant closedAt, Map<Long, CheckRow> checks, Map<Long, TradeRow> trades) {
    if (!"SIGNAL".equals(c.outcome())) {
      return new Path(
          "READ",
          null,
          skipStage(c.skipReason()),
          c.skipReason(),
          seconds(closedAt, c.decidedAt()));
    }
    return signalPath("READ", null, c.id(), closedAt, checks, trades, null);
  }

  /** One trade-map idea, from arming to where it ended. */
  private static Path ideaPath(
      IdeaRow idea,
      Instant closedAt,
      Map<Long, FiredRow> fired,
      Map<Long, CheckRow> checks,
      Map<Long, TradeRow> trades) {
    Long at = seconds(closedAt, idea.closedAt());
    return switch (idea.status()) {
      case "WAITING" -> new Path("IDEA", idea.id(), CloseStage.WAITING, null, null);
      case "EXPIRED" -> new Path("IDEA", idea.id(), CloseStage.EXPIRED, idea.closedDetail(), at);
      case "FIRED" -> {
        FiredRow f = idea.firedDecisionId() == null ? null : fired.get(idea.firedDecisionId());
        if (f == null) {
          yield new Path("IDEA", idea.id(), CloseStage.NOT_CHECKED, idea.closedDetail(), at);
        }
        if (!"SIGNAL".equals(f.outcome())) {
          yield new Path(
              "IDEA",
              idea.id(),
              skipStage(f.skipReason()),
              f.skipReason(),
              seconds(closedAt, f.decidedAt()));
        }
        yield signalPath("IDEA", idea.id(), f.id(), closedAt, checks, trades, idea.closedDetail());
      }
      default -> new Path("IDEA", idea.id(), CloseStage.REPLACED, idea.closedDetail(), at);
    };
  }

  /** A signal: the account's check, then its order and fill. */
  private static Path signalPath(
      String kind,
      Long ideaId,
      long decisionId,
      Instant closedAt,
      Map<Long, CheckRow> checks,
      Map<Long, TradeRow> trades,
      String unactedDetail) {
    CheckRow check = checks.get(decisionId);
    if (check == null) {
      return new Path(kind, ideaId, CloseStage.NOT_CHECKED, unactedDetail, null);
    }
    Long checked = seconds(closedAt, check.checkedAt());
    if (!check.allowed()) {
      return new Path(kind, ideaId, CloseStage.VETOED, check.vetoCodes(), checked);
    }
    TradeRow trade = trades.get(decisionId);
    if (trade == null) {
      return "PAPER".equals(check.mode())
          ? new Path(kind, ideaId, CloseStage.PAPER, null, checked)
          : new Path(kind, ideaId, CloseStage.NOT_CHECKED, "Allowed, no order recorded", checked);
    }
    if ("REJECTED".equals(trade.status())) {
      return new Path(
          kind, ideaId, CloseStage.SEND_FAILED, trade.note(), seconds(closedAt, trade.createdAt()));
    }
    if (trade.filledContracts() > 0) {
      return new Path(kind, ideaId, CloseStage.FILLED, null, seconds(closedAt, trade.openedAt()));
    }
    if (NOT_FILLED.contains(trade.status())) {
      return new Path(kind, ideaId, CloseStage.NOT_FILLED, trade.note(), null);
    }
    return new Path(kind, ideaId, CloseStage.SENT, null, seconds(closedAt, trade.createdAt()));
  }

  /**
   * The stage of a skip reason.
   *
   * @param reason skip reason code
   * @return not read, read failed, or passed
   */
  static CloseStage skipStage(String reason) {
    if (READ_FAILED.equals(reason)) {
      return CloseStage.READ_FAILED;
    }
    return NOT_READ.contains(reason) ? CloseStage.NOT_READ : CloseStage.PASSED;
  }

  /** Seconds from the close to a moment, or {@code null} when the moment is unknown. */
  private static Long seconds(Instant closedAt, Instant at) {
    return at == null ? null : Duration.between(closedAt, at).toSeconds();
  }

  /** A candle size's length; an unknown code counts as zero. */
  private static Duration duration(String code) {
    try {
      return Timeframe.fromCode(code).duration();
    } catch (RuntimeException e) {
      return Duration.ZERO;
    }
  }
}
