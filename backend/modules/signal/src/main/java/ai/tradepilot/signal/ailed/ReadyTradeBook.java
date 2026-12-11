package ai.tradepilot.signal.ailed;

import ai.tradepilot.analysis.judge.ReadyTrade;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * The ready trades code is watching (ADR-0039), kept in memory for the live price check (many times
 * a second) and stored so they survive a restart. Each new read of an instrument replaces its
 * earlier ready trades. A trade leaves the book once: fired, expired, replaced, or stopped out
 * before its trigger; the database update decides, so two app instances never fire it twice.
 */
@Component
public class ReadyTradeBook {

  private static final Logger log = LoggerFactory.getLogger(ReadyTradeBook.class);

  private final ReadyTradeRepository repository;
  private final Clock clock;
  private final Map<String, List<ArmedTrade>> waiting = new ConcurrentHashMap<>();
  private volatile boolean loaded;

  /**
   * @param repository stored ready trades
   * @param clock time source
   */
  public ReadyTradeBook(ReadyTradeRepository repository, Clock clock) {
    this.repository = repository;
    this.clock = clock;
  }

  /**
   * Replaces an instrument's ready trades with those of a new read.
   *
   * @param symbol instrument
   * @param sourceDecisionId the read
   * @param ideas the AI's ready trades (possibly empty)
   * @param atr average candle range at the read
   * @param price the price at the read
   * @return the armed trades
   */
  public synchronized List<ArmedTrade> arm(
      String symbol, long sourceDecisionId, List<ReadyTrade> ideas, double atr, double price) {
    load();
    Instant now = clock.instant();
    for (ArmedTrade old : waiting.getOrDefault(symbol, List.of())) {
      repository.close(old.id(), ReadyTradeStatus.REPLACED, "A newer read replaced it", now);
    }
    List<ArmedTrade> armed = new CopyOnWriteArrayList<>();
    for (ReadyTrade idea : ideas) {
      ArmedTrade saved =
          repository.save(
              new ArmedTrade(
                  null,
                  symbol,
                  sourceDecisionId,
                  idea,
                  idea.conviction(),
                  atr,
                  price,
                  now,
                  now.plus(Duration.ofMinutes(idea.validMinutes()))));
      armed.add(saved);
      log.info(
          "Ready trade #{} armed for {}: {} {} at {} (stop {}, TP1 {}), valid {} min: {}",
          saved.id(),
          symbol,
          idea.direction(),
          idea.setupType(),
          idea.trigger(),
          idea.stop(),
          idea.target1(),
          idea.validMinutes(),
          idea.reason());
    }
    waiting.put(symbol, armed);
    return List.copyOf(armed);
  }

  /**
   * Checks an instrument's ready trades against a live price: returns those whose trigger traded
   * (now closed as fired), and drops those that expired or reached their stop first. Returns at
   * once when the instrument has none.
   *
   * @param symbol instrument
   * @param price the live price
   * @return the trades to enter now
   */
  public List<ArmedTrade> onPrice(String symbol, double price) {
    if (!loaded) {
      synchronized (this) {
        load();
      }
    }
    List<ArmedTrade> list = waiting.get(symbol);
    if (list == null || list.isEmpty()) {
      return List.of();
    }
    Instant now = clock.instant();
    List<ArmedTrade> fire = new ArrayList<>();
    for (ArmedTrade t : list) {
      if (!now.isBefore(t.expiresAt())) {
        close(list, t, ReadyTradeStatus.EXPIRED, "Its time ran out before the trigger", now);
      } else if (t.stoppedBy(price)) {
        close(
            list,
            t,
            ReadyTradeStatus.STOPPED_OUT_FIRST,
            "The price reached the stop %s before the trigger".formatted(t.idea().stop()),
            now);
      } else if (t.triggeredBy(price)
          && close(
              list,
              t,
              ReadyTradeStatus.FIRED,
              "The price reached the trigger at %s".formatted(price),
              now)) {
        fire.add(t);
      }
    }
    return fire;
  }

  /**
   * The ready trades waiting for one instrument.
   *
   * @param symbol instrument
   * @return the trades
   */
  public List<ArmedTrade> waiting(String symbol) {
    return List.copyOf(waiting.getOrDefault(symbol, List.of()));
  }

  /**
   * Every ready trade waiting, by instrument then age.
   *
   * @return the trades
   */
  public List<ArmedTrade> all() {
    if (!loaded) {
      synchronized (this) {
        load();
      }
    }
    return waiting.entrySet().stream()
        .sorted(Map.Entry.comparingByKey())
        .flatMap(e -> e.getValue().stream())
        .toList();
  }

  /** Removes a trade from the book and closes it in the store; {@code true} if this call did. */
  private boolean close(
      List<ArmedTrade> list, ArmedTrade t, ReadyTradeStatus status, String detail, Instant now) {
    if (!list.remove(t)) {
      return false;
    }
    boolean closed = repository.close(t.id(), status, detail, now);
    log.info("Ready trade #{} {} {}: {}", t.id(), t.symbol(), status, detail);
    return closed;
  }

  /** Loads the waiting trades once, after a restart. */
  private void load() {
    if (loaded) {
      return;
    }
    for (ArmedTrade t : repository.findWaiting()) {
      waiting.computeIfAbsent(t.symbol(), s -> new CopyOnWriteArrayList<>()).add(t);
    }
    loaded = true;
    log.info("Ready trades loaded: {}", waiting.values().stream().mapToInt(List::size).sum());
  }
}
