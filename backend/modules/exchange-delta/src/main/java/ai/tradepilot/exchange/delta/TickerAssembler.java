package ai.tradepilot.exchange.delta;

import ai.tradepilot.common.domain.Ticker;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Merges Delta's market data channels into one up-to-date {@link Ticker} per symbol.
 *
 * <p>Why: {@code v2/ticker} is complete but arrives only every 5 seconds; {@code all_trades} and
 * {@code mark_price} (or an order book channel where the exchange allows one) arrive within a
 * second but carry only part of the picture. Each fast update patches the fields it knows onto the
 * last full ticker, so listeners still receive a whole {@link Ticker}, just far more often
 * (ADR-0021).
 *
 * <p>One source per field group (ADR-0021 amendment 4): on the Delta India testnet the 5-second
 * ticker's {@code close} and quotes differed by tens of dollars from the trades and mark price
 * channels, so letting both write the same field made the BTC price flip by about 50 every second.
 * Therefore:
 *
 * <ul>
 *   <li>Last price: once a trade has been seen for a symbol, only trades set it.
 *   <li>Bid/ask and mark price: while a fast channel has set them within {@code fastSourceTtl}, the
 *       ticker leaves them alone; if the fast channel goes quiet, the ticker takes over again.
 *   <li>Volume always comes from the ticker.
 * </ul>
 *
 * <p>Within one source, an update older (by exchange time) than the value already held is ignored.
 *
 * <p>Not thread-safe: the stream calls it from one socket at a time, one message at a time.
 */
final class TickerAssembler {

  /** How long a fast channel keeps ownership of quotes and mark price after its last update. */
  static final Duration DEFAULT_FAST_SOURCE_TTL = Duration.ofSeconds(15);

  private final Map<String, State> states = new HashMap<>();
  private final Clock clock;
  private final Duration fastSourceTtl;

  /** Creates an assembler on the system clock with the default fast source window. */
  TickerAssembler() {
    this(Clock.systemUTC(), DEFAULT_FAST_SOURCE_TTL);
  }

  /**
   * Creates an assembler.
   *
   * @param clock clock used to age fast channel ownership (local time, not exchange time)
   * @param fastSourceTtl how long a fast channel owns quotes and mark price after its last update
   */
  TickerAssembler(Clock clock, Duration fastSourceTtl) {
    this.clock = clock;
    this.fastSourceTtl = fastSourceTtl;
  }

  /**
   * Applies a full ticker. Volume always comes from here; the other fields only when no fast
   * channel owns them and the snapshot is not older than the value held.
   *
   * @param ticker full ticker from {@code v2/ticker}
   * @return the merged ticker to publish
   */
  Ticker onTicker(Ticker ticker) {
    State previous = states.get(ticker.symbol());
    Instant at = ticker.timestamp();
    if (previous == null) {
      states.put(ticker.symbol(), new State(ticker, at, at, at, null, null, false));
      return ticker;
    }
    Instant now = clock.instant();
    boolean takeLast = !previous.tradesSeen() && !isOlder(at, previous.lastAt());
    boolean takeQuotes = !owned(previous.quotesFastAt(), now) && !isOlder(at, previous.quotesAt());
    boolean takeMark = !owned(previous.markFastAt(), now) && !isOlder(at, previous.markAt());
    Ticker current = previous.ticker();
    Ticker merged =
        new Ticker(
            ticker.symbol(),
            takeLast ? ticker.lastPrice() : current.lastPrice(),
            takeMark ? ticker.markPrice() : current.markPrice(),
            takeQuotes ? ticker.bestBid() : current.bestBid(),
            takeQuotes ? ticker.bestAsk() : current.bestAsk(),
            ticker.volume24h(),
            latest(at, current.timestamp()));
    states.put(
        ticker.symbol(),
        new State(
            merged,
            takeQuotes ? orElse(at, previous.quotesAt()) : previous.quotesAt(),
            takeLast ? orElse(at, previous.lastAt()) : previous.lastAt(),
            takeMark ? orElse(at, previous.markAt()) : previous.markAt(),
            previous.quotesFastAt(),
            previous.markFastAt(),
            previous.tradesSeen()));
    return merged;
  }

  /**
   * Applies a best bid and ask update and makes the order book the owner of the quotes.
   *
   * @param update top of book from an order book channel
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
            previous.markAt(),
            clock.instant(),
            previous.markFastAt(),
            previous.tradesSeen()));
    return Optional.of(merged);
  }

  /**
   * Applies a mark price update: the mark price, and the best bid and ask when present. The channel
   * becomes the owner of whatever it set.
   *
   * @param update mark price from {@code mark_price}
   * @return the merged ticker, or empty if no full ticker is known yet or the update is outdated
   */
  Optional<Ticker> onMarkPrice(DeltaWsMessage.MarkPrice update) {
    State previous = states.get(update.symbol());
    if (previous == null || isOlder(update.timestamp(), previous.markAt())) {
      return Optional.empty();
    }
    Instant now = clock.instant();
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
    states.put(
        update.symbol(),
        new State(
            merged,
            hasQuotes ? orElse(update.timestamp(), previous.quotesAt()) : previous.quotesAt(),
            previous.lastAt(),
            orElse(update.timestamp(), previous.markAt()),
            hasQuotes ? now : previous.quotesFastAt(),
            now,
            previous.tradesSeen()));
    return Optional.of(merged);
  }

  /**
   * Applies one trade as the new last price. From the first trade on, the ticker no longer sets the
   * last price for this symbol.
   *
   * @param trade execution from {@code all_trades}
   * @return the merged ticker, or empty if no full ticker is known yet or the trade is outdated
   */
  Optional<Ticker> onTrade(DeltaWsMessage.Trade trade) {
    State previous = states.get(trade.symbol());
    if (previous == null
        || (previous.tradesSeen() && isOlder(trade.timestamp(), previous.lastAt()))) {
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
            previous.markAt(),
            previous.quotesFastAt(),
            previous.markFastAt(),
            true));
    return Optional.of(merged);
  }

  /** Returns whether a fast channel that last wrote at {@code fastAt} still owns its fields. */
  private boolean owned(Instant fastAt, Instant now) {
    return fastAt != null && Duration.between(fastAt, now).compareTo(fastSourceTtl) < 0;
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
   * @param quotesFastAt local time a fast channel last set the bid and ask, or {@code null}
   * @param markFastAt local time the mark price channel last set the mark price, or {@code null}
   * @param tradesSeen whether a trade has set the last price, after which only trades do
   */
  private record State(
      Ticker ticker,
      Instant quotesAt,
      Instant lastAt,
      Instant markAt,
      Instant quotesFastAt,
      Instant markFastAt,
      boolean tradesSeen) {}
}
