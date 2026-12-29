package ai.tradepilot.notification.feed;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Test double for {@link AlertFeed}: rows are added by the test. */
class InMemoryAlertFeed implements AlertFeed {

  final List<TradeStep> trades = new ArrayList<>();
  final List<DisciplineStep> discipline = new ArrayList<>();
  final List<ReviewRow> reviews = new ArrayList<>();
  final List<StrategyHealthRow> strategyActions = new ArrayList<>();
  final List<TradeReviewRow> tradeReviews = new ArrayList<>();
  final List<TrialRow> trialsPassed = new ArrayList<>();
  final List<TrialRow> trialsExtended = new ArrayList<>();
  final Set<Long> toldExtended = new HashSet<>();
  final Map<FeedSource, Cursor> cursors = new EnumMap<>(FeedSource.class);

  /** {@inheritDoc} */
  @Override
  public Cursor head(FeedSource source) {
    long max =
        switch (source) {
          case TRADE_STEPS -> trades.stream().mapToLong(TradeStep::eventId).max().orElse(0);
          case DISCIPLINE -> discipline.stream().mapToLong(DisciplineStep::id).max().orElse(0);
          case REVIEWS -> reviews.stream().mapToLong(ReviewRow::id).max().orElse(0);
          case STRATEGY_HEALTH ->
              strategyActions.stream().mapToLong(StrategyHealthRow::id).max().orElse(0);
          case TRADE_REVIEWS -> tradeReviews.stream().mapToLong(TradeReviewRow::id).max().orElse(0);
          case TRIALS_PASSED -> trialsPassed.stream().mapToLong(TrialRow::id).max().orElse(0);
          default -> 0;
        };
    return new Cursor(max, null);
  }

  /** {@inheritDoc} */
  @Override
  public List<TradeStep> tradeSteps(Cursor after, int limit) {
    return trades.stream().filter(t -> t.eventId() > after.lastId()).limit(limit).toList();
  }

  /** {@inheritDoc} */
  @Override
  public List<DisciplineStep> discipline(Cursor after, int limit) {
    return discipline.stream().filter(d -> d.id() > after.lastId()).limit(limit).toList();
  }

  /** {@inheritDoc} */
  @Override
  public List<ReadyTradeRow> readyArmed(Cursor after, int limit) {
    return List.of();
  }

  /** {@inheritDoc} */
  @Override
  public List<ReadyTradeRow> readyFired(Cursor after, int limit) {
    return List.of();
  }

  /** {@inheritDoc} */
  @Override
  public List<ReviewRow> reviews(Cursor after, int limit) {
    return reviews.stream().filter(r -> r.id() > after.lastId()).limit(limit).toList();
  }

  @Override
  public List<StrategyHealthRow> strategyActions(Cursor after, int limit) {
    return strategyActions.stream().filter(r -> r.id() > after.lastId()).limit(limit).toList();
  }

  /** {@inheritDoc} */
  @Override
  public List<TradeReviewRow> tradeReviews(Cursor after, int limit) {
    return tradeReviews.stream().filter(r -> r.id() > after.lastId()).limit(limit).toList();
  }

  /** {@inheritDoc} */
  @Override
  public List<TrialRow> trialsPassed(Cursor after, int limit) {
    return trialsPassed.stream().filter(r -> r.id() > after.lastId()).limit(limit).toList();
  }

  /** {@inheritDoc} */
  @Override
  public List<TrialRow> trialsExtended(int limit) {
    return trialsExtended.stream()
        .filter(r -> !toldExtended.contains(r.id()))
        .limit(limit)
        .toList();
  }

  /** {@inheritDoc} */
  @Override
  public void markTrialExtended(long id) {
    toldExtended.add(id);
  }

  /** {@inheritDoc} */
  @Override
  public Optional<Cursor> cursor(FeedSource source) {
    return Optional.ofNullable(cursors.get(source));
  }

  /** {@inheritDoc} */
  @Override
  public void saveCursor(FeedSource source, Cursor cursor) {
    cursors.put(source, cursor);
  }
}
