package ai.tradepilot.notification.feed;

import java.util.List;
import java.util.Optional;

/**
 * Port: the new rows that may become alerts, read from other modules' audit tables. Every method
 * returns rows strictly after the cursor, oldest first.
 */
public interface AlertFeed {

  /**
   * Where a source stands now, so a first start begins at the present instead of replaying the
   * past.
   *
   * @param source the source
   * @return the newest row's cursor
   */
  Cursor head(FeedSource source);

  /**
   * First fills, partial exits and closes of trades.
   *
   * @param after cursor
   * @param limit maximum rows
   * @return rows, oldest first
   */
  List<TradeStep> tradeSteps(Cursor after, int limit);

  /**
   * Discipline events.
   *
   * @param after cursor
   * @param limit maximum rows
   * @return rows, oldest first
   */
  List<DisciplineStep> discipline(Cursor after, int limit);

  /**
   * Ready trades armed.
   *
   * @param after cursor (by id)
   * @param limit maximum rows
   * @return rows, oldest first
   */
  List<ReadyTradeRow> readyArmed(Cursor after, int limit);

  /**
   * Ready trades that fired.
   *
   * @param after cursor (by time fired, then id)
   * @param limit maximum rows
   * @return rows, oldest first
   */
  List<ReadyTradeRow> readyFired(Cursor after, int limit);

  /**
   * Nightly reviews written.
   *
   * @param after cursor
   * @param limit maximum rows
   * @return rows, oldest first
   */
  List<ReviewRow> reviews(Cursor after, int limit);

  /**
   * Health checks that replaced, stopped or suggested replacing an adopted strategy (ADR-0067); a
   * playbook's parts checked together give one row.
   *
   * @param after cursor
   * @param limit maximum rows
   * @return rows, oldest first
   */
  List<StrategyHealthRow> strategyActions(Cursor after, int limit);

  /**
   * The AI's reviews of trades that closed shortly before (ADR-0135). One written much later, after
   * the app was off or the AI budget was used up, is left to the Trades page.
   *
   * @param after cursor
   * @param limit maximum rows
   * @return rows, oldest first
   */
  List<TradeReviewRow> tradeReviews(Cursor after, int limit);

  /**
   * Trials of new strategies that ended by themselves (ADR-0157); not those the trader ended in the
   * app. A playbook gives one row.
   *
   * @param after cursor (by time ended, then id)
   * @param limit maximum rows
   * @return rows, oldest first
   */
  List<TrialRow> trialsPassed(Cursor after, int limit);

  /**
   * Trials that go on after their planned end and were not marked with {@link #markTrialExtended}
   * (ADR-0157). A playbook gives one row.
   *
   * @param limit maximum rows
   * @return rows, oldest first
   */
  List<TrialRow> trialsExtended(int limit);

  /**
   * Remembers for good that a trial's extension was handled, so it is told once.
   *
   * @param id the row's id
   */
  void markTrialExtended(long id);

  /**
   * The stored cursor of a source.
   *
   * @param source the source
   * @return its cursor, empty before the first start
   */
  Optional<Cursor> cursor(FeedSource source);

  /**
   * Stores a source's cursor.
   *
   * @param source the source
   * @param cursor where it got to
   */
  void saveCursor(FeedSource source, Cursor cursor);
}
