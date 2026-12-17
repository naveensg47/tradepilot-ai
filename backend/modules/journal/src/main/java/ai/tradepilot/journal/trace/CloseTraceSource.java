package ai.tradepilot.journal.trace;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Read-only access to the rows a close trace is built from (R11). */
public interface CloseTraceSource {

  /**
   * A stored read of a candle close.
   *
   * @param id decision id
   * @param symbol instrument
   * @param timeframe candle size code
   * @param candleOpen when the candle opened
   * @param decidedAt when the read was stored
   * @param outcome {@code SIGNAL} or {@code SKIPPED}
   * @param skipReason skip reason code, or {@code null}
   * @param skipDetail skip detail, or {@code null}
   * @param aiLatencyMs AI time, or {@code null}
   */
  record CloseRow(
      long id,
      String symbol,
      String timeframe,
      Instant candleOpen,
      Instant decidedAt,
      String outcome,
      String skipReason,
      String skipDetail,
      Integer aiLatencyMs) {}

  /**
   * A trade-map idea armed by a read.
   *
   * @param id idea id
   * @param sourceDecisionId the read that armed it
   * @param status WAITING, FIRED, EXPIRED, REPLACED or STOPPED_OUT_FIRST
   * @param closedDetail why it ended, or {@code null}
   * @param closedAt when it ended, or {@code null}
   * @param firedDecisionId the decision made when it fired, or {@code null}
   */
  record IdeaRow(
      long id,
      long sourceDecisionId,
      String status,
      String closedDetail,
      Instant closedAt,
      Long firedDecisionId) {}

  /**
   * The decision made when an idea fired.
   *
   * @param id decision id
   * @param outcome {@code SIGNAL} or {@code SKIPPED}
   * @param skipReason skip reason code, or {@code null}
   * @param decidedAt when it was stored
   */
  record FiredRow(long id, String outcome, String skipReason, Instant decidedAt) {}

  /**
   * The account's safety check of a signal.
   *
   * @param decisionId the signal's decision
   * @param allowed whether it passed
   * @param vetoCodes the veto codes, comma separated, or empty
   * @param mode {@code PAPER} or {@code EXCHANGE}
   * @param checkedAt when
   */
  record CheckRow(
      long decisionId, boolean allowed, String vetoCodes, String mode, Instant checkedAt) {}

  /**
   * The account's order for a signal.
   *
   * @param decisionId the signal's decision
   * @param status trade status
   * @param filledContracts contracts filled
   * @param createdAt when it was saved and sent
   * @param openedAt when the entry filled, or {@code null}
   * @param note why it was refused or ended, or {@code null}
   */
  record TradeRow(
      long decisionId,
      String status,
      long filledContracts,
      Instant createdAt,
      Instant openedAt,
      String note) {}

  /**
   * The newest candle-close reads since a moment (fired-idea decisions are not closes).
   *
   * @param symbol instrument, or {@code null} for all
   * @param since earliest decision time
   * @param limit most rows
   * @return reads, newest candle first
   */
  List<CloseRow> closes(String symbol, Instant since, int limit);

  /**
   * Ideas armed by these reads (re-entries excluded: they come from a stopped trade, not a close).
   *
   * @param decisionIds the reads
   * @return ideas, oldest first
   */
  List<IdeaRow> ideas(Collection<Long> decisionIds);

  /**
   * Decisions made when ideas fired.
   *
   * @param decisionIds those decisions
   * @return by id
   */
  Map<Long, FiredRow> fired(Collection<Long> decisionIds);

  /**
   * The account's checks of these decisions.
   *
   * @param userId account
   * @param decisionIds decisions
   * @return by decision id
   */
  Map<Long, CheckRow> checks(UUID userId, Collection<Long> decisionIds);

  /**
   * The account's orders for these decisions.
   *
   * @param userId account
   * @param decisionIds decisions
   * @return by decision id
   */
  Map<Long, TradeRow> trades(UUID userId, Collection<Long> decisionIds);
}
