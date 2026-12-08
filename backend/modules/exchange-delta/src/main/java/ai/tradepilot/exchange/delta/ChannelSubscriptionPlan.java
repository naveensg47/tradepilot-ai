package ai.tradepilot.exchange.delta;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Decides which Delta channel to subscribe next, one at a time, with fallback names.
 *
 * <p>Why: Delta rejects a whole subscribe message ("Subscription forbidden: Invalid channel array")
 * when any channel in it is unknown, and the channel names differ between Delta's hosts and API
 * versions (for example {@code l1_orderbook} vs {@code ob_l1}, {@code all_trades} vs {@code
 * trades}). Subscribing one channel per message and waiting for its answer means:
 *
 * <ul>
 *   <li>a refused channel never takes the others down with it, and
 *   <li>each answer belongs to exactly one channel, so the next candidate name can be tried.
 * </ul>
 *
 * <p>Pure state machine with no I/O, so every path is unit tested. Not thread-safe: the stream
 * calls it from one socket's callbacks, one message at a time. A new plan is made per connection.
 */
final class ChannelSubscriptionPlan {

  /**
   * One kind of data we want, with the channel names Delta may know it by, best first.
   *
   * @param purpose what the feed is for, for logs
   * @param candidates channel names to try in order
   * @param required whether prices cannot work without it (only the full ticker)
   */
  record Feed(String purpose, List<String> candidates, boolean required) {

    /** Validates and copies the candidate list. */
    Feed {
      if (candidates.isEmpty()) {
        throw new IllegalArgumentException("feed " + purpose + " needs at least one channel name");
      }
      candidates = List.copyOf(candidates);
    }
  }

  /**
   * Outcome of one feed once the plan is done.
   *
   * @param feed the feed
   * @param channel the accepted channel name, or {@code null} if every candidate was refused
   */
  record Result(Feed feed, String channel) {

    /** Returns whether a channel was accepted for this feed. */
    boolean subscribed() {
      return channel != null;
    }
  }

  private final List<Feed> feeds;
  private final List<Result> results = new ArrayList<>();
  private int feedIndex;
  private int candidateIndex;
  private boolean awaiting;

  /**
   * @param feeds feeds to subscribe, in order
   */
  ChannelSubscriptionPlan(List<Feed> feeds) {
    this.feeds = List.copyOf(feeds);
  }

  /**
   * Returns the channel to subscribe now, and marks it as awaiting an answer.
   *
   * @return the channel name, or empty if an answer is still pending or the plan is done
   */
  Optional<String> next() {
    if (awaiting || isDone()) {
      return Optional.empty();
    }
    awaiting = true;
    return Optional.of(pending());
  }

  /**
   * Returns the channel name currently awaiting an answer.
   *
   * @return the name, or {@code null} when nothing is pending
   */
  String awaitingChannel() {
    return awaiting ? pending() : null;
  }

  /** Records that Delta accepted the pending channel; moves to the next feed. */
  void accepted() {
    if (!awaiting) {
      return;
    }
    results.add(new Result(currentFeed(), pending()));
    advanceFeed();
  }

  /**
   * Records that Delta refused the pending channel; the next candidate name of the same feed is
   * tried, or the feed is given up if none is left.
   */
  void refused() {
    if (!awaiting) {
      return;
    }
    awaiting = false;
    candidateIndex++;
    if (candidateIndex >= currentFeed().candidates().size()) {
      results.add(new Result(currentFeed(), null));
      advanceFeed();
    }
  }

  /** Returns whether every feed has an outcome. */
  boolean isDone() {
    return feedIndex >= feeds.size();
  }

  /** Returns the outcome of every finished feed, in order. */
  List<Result> results() {
    return List.copyOf(results);
  }

  /** Returns the feed being worked on. */
  private Feed currentFeed() {
    return feeds.get(feedIndex);
  }

  /** Returns the candidate name being tried. */
  private String pending() {
    return currentFeed().candidates().get(candidateIndex);
  }

  /** Moves on to the first candidate of the next feed. */
  private void advanceFeed() {
    awaiting = false;
    feedIndex++;
    candidateIndex = 0;
  }
}
