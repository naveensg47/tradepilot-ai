package ai.tradepilot.signal.decision;

import ai.tradepilot.analysis.judge.SetupReplay;
import ai.tradepilot.analysis.judge.SetupRequest;
import ai.tradepilot.common.domain.MarketNews;
import ai.tradepilot.common.domain.TimeRange;
import ai.tradepilot.common.domain.Timeframe;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

/** Persistence port for decisions and their signals (Repository pattern). */
public interface DecisionRepository {

  /**
   * Tells whether a decision already exists for this candle, so a repeated event never analyses (or
   * calls the AI) twice.
   *
   * @param symbol instrument symbol
   * @param timeframe candle timeframe
   * @param candleOpenTime candle open time
   * @return {@code true} if one exists
   */
  boolean exists(String symbol, Timeframe timeframe, Instant candleOpenTime);

  /**
   * Stores a decision and, for a signal, its plan, in one transaction.
   *
   * @param decision the decision without an id
   * @return the decision with its id
   */
  Decision save(Decision decision);

  /**
   * Loads one decision.
   *
   * @param id decision id
   * @return the decision, if it exists
   */
  Optional<Decision> findById(long id);

  /**
   * Loads the newest decisions, newest first.
   *
   * @param symbol only this instrument, or {@code null} for all
   * @param outcome only this outcome, or {@code null} for both
   * @param limit maximum rows
   * @return decisions, newest first
   */
  default List<Decision> findRecent(String symbol, DecisionOutcome outcome, int limit) {
    return findRecent(symbol, outcome, TimeRange.ANY, limit);
  }

  /**
   * Loads the newest decisions made inside a range, newest first (ADR-0117). The range is part of
   * the query, so an old day is found however many decisions came after it.
   *
   * @param symbol only this instrument, or {@code null} for all
   * @param outcome only this outcome, or {@code null} for both
   * @param range when the decision was made
   * @param limit maximum rows
   * @return decisions, newest first
   */
  List<Decision> findRecent(String symbol, DecisionOutcome outcome, TimeRange range, int limit);

  /**
   * Like {@link #findRecent(String, DecisionOutcome, TimeRange, int)}, without the candles that
   * nobody read because the market was closed (ADR-0119, amendment 1). They are left out in the
   * query, so a weekend of them cannot push the real reads out of the page.
   *
   * @param symbol only this instrument, or {@code null} for all
   * @param outcome only this outcome, or {@code null} for both
   * @param range when the decision was made
   * @param limit maximum rows
   * @return decisions made while the market was open, newest first
   */
  List<Decision> findRecentReads(
      String symbol, DecisionOutcome outcome, TimeRange range, int limit);

  /**
   * Loads every decision of one outcome made since a moment, newest first (R09). The period is
   * filtered in the query, so a busy instrument cannot push older calls of the period out of a
   * fixed-size page; the limit is only a safety cap the caller checks.
   *
   * @param outcome only this outcome
   * @param since earliest decision time, inclusive
   * @param limit maximum rows; ask for one more than you will keep to detect a cut
   * @return decisions, newest candle first, ties by newest id
   */
  default List<Decision> findSince(DecisionOutcome outcome, Instant since, int limit) {
    return findRecent(null, outcome, limit).stream()
        .filter(d -> d.decidedAt() != null && !d.decidedAt().isBefore(since))
        .toList();
  }

  /**
   * Stores the news the AI was shown for a decision (ADR-0028), kept apart from {@link Decision} so
   * the many places that build decisions stay unchanged.
   *
   * @param decisionId stored decision id
   * @param news headlines, Fear and Greed and upcoming events
   */
  void attachNews(long decisionId, MarketNews news);

  /**
   * Reads the news stored with a decision.
   *
   * @param decisionId decision id
   * @return the news, or empty when none was stored
   */
  Optional<MarketNews> findNews(long decisionId);

  /**
   * Keeps everything the AI was shown for a decision (ADR-0140), so that other instructions can be
   * tested on the same facts later. News and the order book of a moment cannot be fetched again.
   *
   * <p>A failure is logged and swallowed: a record for later tests must never stop a trade.
   *
   * @param decisionId stored decision id
   * @param facts what the AI was shown
   */
  void attachFacts(long decisionId, SetupRequest facts);

  /** Private setup capture, never included in decision queries. */
  default void attachReplay(long decisionId, SetupReplay replay) {}

  /**
   * Reads what the AI was shown for a decision.
   *
   * @param decisionId decision id
   * @return the facts, or empty for decisions without an AI read or from before V76
   */
  Optional<SetupRequest> findFacts(long decisionId);

  /**
   * Counts decisions by instrument and result since a moment, for the "Why no trades?" report.
   *
   * @param since earliest decision time
   * @return one row per instrument and result ({@code SIGNAL} or a skip reason), largest first
   */
  List<OutcomeCount> countOutcomes(Instant since);

  /**
   * Counts decisions by instrument and result in a window (the nightly review, ADR-0043).
   * Implementations that keep no history may count from {@code since} only.
   *
   * @param since earliest decision time, inclusive
   * @param until latest decision time, exclusive
   * @return one row per instrument and result, largest first
   */
  default List<OutcomeCount> countOutcomes(Instant since, Instant until) {
    return countOutcomes(since);
  }

  /**
   * How many decisions of one instrument ended one way.
   *
   * @param symbol instrument symbol
   * @param result {@code SIGNAL} or a {@link SkipReason} name
   * @param count number of decisions
   * @param avgAiLatencyMs average AI answer time of those decisions, or {@code null} without AI
   */
  record OutcomeCount(String symbol, String result, long count, Long avgAiLatencyMs) {}
}
