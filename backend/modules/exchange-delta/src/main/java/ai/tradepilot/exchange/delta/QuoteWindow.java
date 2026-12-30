package ai.tradepilot.exchange.delta;

import ai.tradepilot.common.exchange.ExchangeVenue;
import ai.tradepilot.common.exchange.ObservedQuote;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Connection-local quote evidence. Never feed this cache into the price assembler. */
final class QuoteWindow {
  private final int generation;
  private final ExchangeVenue venue;
  private final Set<String> symbols;
  private final Map<String, ObservedQuote> latest = new ConcurrentHashMap<>();

  /** An empty window for one connection to one account. */
  QuoteWindow(int generation, ExchangeVenue venue, Set<String> symbols) {
    this.generation = generation;
    this.venue = venue;
    this.symbols = symbols;
  }

  /** The connection these quotes came from. */
  int generation() {
    return generation;
  }

  /** A copy that later messages cannot change. */
  Map<String, ObservedQuote> snapshot() {
    return Map.copyOf(latest);
  }

  /** Keeps the quote of a ticker or book message, unless it is undated, late or from the future. */
  void observe(DeltaWsMessage message, Instant at) {
    ObservedQuote quote;
    if (message instanceof DeltaWsMessage.TopOfBook b) {
      quote =
          new ObservedQuote(venue, b.symbol(), "BOOK", b.bestBid(), b.bestAsk(), b.timestamp(), at);
    } else if (message instanceof DeltaWsMessage.TickerUpdate update) {
      var t = update.ticker();
      quote =
          new ObservedQuote(
              venue, t.symbol(), "TICKER", t.bestBid(), t.bestAsk(), t.timestamp(), at);
    } else return;
    if (quote.symbol() == null
        || !symbols.contains(quote.symbol())
        || quote.exchangeAt() == null
        || quote.exchangeAt().isAfter(at)) return;
    latest.compute(
        quote.symbol(),
        (symbol, old) -> old != null && old.exchangeAt().isAfter(quote.exchangeAt()) ? old : quote);
  }
}
