package ai.tradepilot.exchange.delta;

import ai.tradepilot.common.domain.Ticker;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Merges Delta's three market data channels into one up-to-date {@link Ticker} per symbol.
 *
 * <p>Why: {@code v2/ticker} is complete but arrives only every 5 seconds; {@code l1_orderbook} and
 * {@code all_trades} arrive within milliseconds but carry only part of the picture. Each fast
 * update patches the fields it knows onto the last full ticker, so listeners still receive a whole
 * {@link Ticker}, just far more often (ADR-0021).
 *
 * <p>Ordering rule: every field group remembers the exchange time it was last set at. An update
 * older than that is not applied to the group, so a 5-second ticker snapshot can never move the
 * bid, ask or last price back to an older value that a fast channel already replaced.
 *
 * <p>Not thread-safe: the stream calls it from one socket at a time, one message at a time.
 */
final class TickerAssembler {

  private final Map<String, State> states = new HashMap<>();

  /**
   * Applies a full ticker. Mark price and volume always come from here; quotes and last price only
   * if this snapshot is not older than what the fast channels delivered.
   *
   * @param ticker full ticker from {@code v2/ticker}
   * @return the merged ticker to publish
   */
  Ticker onTicker(Ticker ticker) {
    State previous = states.get(ticker.symbol());
    if (previous == null) {
      State first = new State(ticker, ticker.timestamp(), ticker.timestamp(), ticker.timestamp());
      states.put(ticker.symbol(), first);
      return ticker;
    }
    Instant at = ticker.timestamp();
    boolean quotesNewer = !isOlder(at, previous.quotesAt());
    boolean lastNewer = !isOlder(at, previous.lastAt());
    boolean markNewer = !isOlder(at, previous.markAt());
    Ticker current = previous.ticker();
    Ticker merged =
        new Ticker(
            ticker.symbol(),
            lastNewer ? ticker.lastPrice() : current.lastPrice(),
            markNewer ? ticker.markPrice() : current.markPrice(),
            quotesNewer ? ticker.bestBid() : current.bestBid(),
            quotesNewer ? ticker.bestAsk() : current.bestAsk(),
            ticker.volume24h(),
            latest(at, current.timestamp()));
    states.put(
        ticker.symbol(),
        new State(
            merged,
            quotesNewer ? at : previous.quotesAt(),
            lastNewer ? at : previous.lastAt(),
            markNewer ? at : previous.markAt()));
    return merged;
  }

  /**
   * Applies a best bid and ask update.
   *
   * @param update top of book from {@code l1_orderbook}
   * @return the merged ticker, or empty if no full ticker is known yet or the update is outdated
   */
  Optional<Ticker> onTopOfBook(DeltaWsMessage.TopOfBook update) {
    State previous = states.get(update.symbol());
    if (previous == null || isOlder(update.timestamp(), previous.quotesAt())) {
      return Optional.empty();
    }
    Ticker current = previous.ticker();
    Ticker merged =
        new Ticker(
            current.symbol(),
            current.lastPrice(),
            current.markPrice(),
            update.bestBid(),
            update.bestAsk(),
            current.volume24h(),
            latest(update.timestamp(), current.timestamp()));
    states.put(
        update.symbol(),
        new State(
            merged,
            orElse(update.timestamp(), previous.quotesAt()),
            previous.lastAt(),
            previous.markAt()));
    return Optional.of(merged);
  }

  /**
   * Applies a mark price update: the mark price, and the best bid and ask when present, under the
   * same ordering rule as {@link #onTopOfBook}.
   *
   * @param update mark price from {@code mark_price}
   * @return the merged ticker, or empty if no full ticker is known yet or the update is outdated
   */
  Optional<Ticker> onMarkPrice(DeltaWsMessage.MarkPrice update) {
    State previous = states.get(update.symbol());
    if (previous == null || isOlder(update.timestamp(), previous.markAt())) {
      return Optional.empty();
    }
    Ticker current = previous.ticker();
    boolean hasQuotes = update.bestBid() != null || update.bestAsk() != null;
    Ticker merged =
        new Ticker(
            current.symbol(),
            current.lastPrice(),
            update.markPrice(),
            hasQuotes ? update.bestBid() : current.bestBid(),
            hasQuotes ? update.bestAsk() : current.bestAsk(),
            current.volume24h(),
            latest(update.timestamp(), current.timestamp()));
    Instant quotesAt =
        hasQuotes ? orElse(update.timestamp(), previous.quotesAt()) : previous.quotesAt();
    states.put(
        update.symbol(),
        new State(
            merged, quotesAt, previous.lastAt(), orElse(update.timestamp(), previous.markAt())));
    return Optional.of(merged);
  }

  /**
   * Applies one trade as the new last price.
   *
   * @param trade execution from {@code all_trades}
   * @return the merged ticker, or empty if no full ticker is known yet or the trade is outdated
   */
  Optional<Ticker> onTrade(DeltaWsMessage.Trade trade) {
    State previous = states.get(trade.symbol());
    if (previous == null || isOlder(trade.timestamp(), previous.lastAt())) {
      return Optional.empty();
    }
    Ticker current = previous.ticker();
    Ticker merged =
        new Ticker(
            current.symbol(),
            trade.price(),
            current.markPrice(),
            current.bestBid(),
            current.bestAsk(),
            current.volume24h(),
            latest(trade.timestamp(), current.timestamp()));
    states.put(
        trade.symbol(),
        new State(
            merged,
            previous.quotesAt(),
            orElse(trade.timestamp(), previous.lastAt()),
            previous.markAt()));
    return Optional.of(merged);
  }

  /** Returns whether {@code at} is known and strictly before {@code reference}. */
  private static boolean isOlder(Instant at, Instant reference) {
    return at != null && reference != null && at.isBefore(reference);
  }

  /** Returns the later of two optional instants. */
  private static Instant latest(Instant a, Instant b) {
    if (a == null) {
      return b;
    }
    return b == null || a.isAfter(b) ? a : b;
  }

  /** Returns {@code value}, or {@code fallback} if it is {@code null}. */
  private static Instant orElse(Instant value, Instant fallback) {
    return value != null ? value : fallback;
  }

  /**
   * Merged state of one symbol.
   *
   * @param ticker latest merged ticker
   * @param quotesAt exchange time the bid and ask were last set at
   * @param lastAt exchange time the last price was last set at
   * @param markAt exchange time the mark price was last set at
   */
  private record State(Ticker ticker, Instant quotesAt, Instant lastAt, Instant markAt) {}
}
