package ai.tradepilot.signal.ailed;

import ai.tradepilot.analysis.judge.ReadyTrade;
import ai.tradepilot.common.domain.Direction;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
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

  /** Ready trades that may wait per instrument (the trade map, ADR-0061). */
  public static final int MAX_WAITING = 4;

  /** A new idea within this many average ranges of an old trigger on the same side replaces it. */
  public static final double SAME_LEVEL_ATR = 0.3;

  private final Map<String, List<ArmedTrade>> waiting = new ConcurrentHashMap<>();

  /** A fired trade without a decision this long after firing was never acted on (R07). */
  static final Duration UNACTED_AFTER = Duration.ofMinutes(2);

  /** The note added to such a trade. */
  static final String UNACTED_NOTE =
      "Not acted on: the app stopped or failed before checking this trade, so no order was sent.";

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
   * Updates the instrument's trade map with a new read (ADR-0061). Earlier ready trades stay armed
   * unless the AI cancels them by number, or a new idea on the same side lies within {@value
   * #SAME_LEVEL_ATR} average ranges of the same trigger (the newer one replaces it). At most
   * {@value #MAX_WAITING} wait per instrument; the oldest give way.
   *
   * @param symbol instrument
   * @param sourceDecisionId the read that gave the ideas
   * @param ideas new ready trades
   * @param cancels numbers of earlier ready trades the AI cancels
   * @param atr the entry chart's average range, kept for the trade's own checks
   * @param price the price at arming, which decides the trigger's side
   * @return the trades armed now
   */
  public synchronized List<ArmedTrade> arm(
      String symbol,
      long sourceDecisionId,
      List<ReadyTrade> ideas,
      List<Long> cancels,
      double atr,
      double price) {
    return arm(symbol, sourceDecisionId, ideas, cancels, atr, price, null);
  }

  /**
   * Updates the trade map with a new read, holding one side only (ADR-0116): buy and sell ideas
   * never wait at the same time, because the second side firing closed the first side's trade early
   * (trades 46 and 52). The side is the trade the read took now, else its strongest idea; ideas on
   * the other side are dropped, and waiting ideas on the other side give way.
   *
   * @param symbol instrument
   * @param sourceDecisionId the read that gave the ideas
   * @param ideas new ready trades
   * @param cancels numbers of earlier ready trades the AI cancels
   * @param atr the entry chart's average range
   * @param price the price at arming
   * @param takenNow the side of a trade the same read takes at once, or {@code null}
   * @return the trades armed now
   */
  public synchronized List<ArmedTrade> arm(
      String symbol,
      long sourceDecisionId,
      List<ReadyTrade> ideas,
      List<Long> cancels,
      double atr,
      double price,
      Direction takenNow) {
    load();
    Instant now = clock.instant();
    List<ArmedTrade> list = waiting.computeIfAbsent(symbol, s -> new CopyOnWriteArrayList<>());
    for (ArmedTrade old : List.copyOf(list)) {
      if (cancels.contains(old.id())) {
        close(list, old, ReadyTradeStatus.REPLACED, "Cancelled by the AI's newer read", now);
      }
    }
    Direction side = side(ideas, takenNow);
    if (side != null) {
      for (ArmedTrade old : List.copyOf(list)) {
        if (old.idea().direction() != side) {
          close(
              list,
              old,
              ReadyTradeStatus.REPLACED,
              "The newer read is on the %s side; the map holds one side only".formatted(side),
              now);
        }
      }
    }
    List<ArmedTrade> armed = new ArrayList<>();
    for (ReadyTrade idea : ideas) {
      if (side != null && idea.direction() != side) {
        log.info(
            "{} ready trade {} at {} dropped: this read is on the {} side and the map holds one"
                + " side only",
            symbol,
            idea.direction(),
            idea.trigger(),
            side);
        continue;
      }
      for (ArmedTrade old : List.copyOf(list)) {
        if (old.idea().direction() == idea.direction()
            && Math.abs(old.idea().trigger() - idea.trigger()) <= SAME_LEVEL_ATR * atr) {
          close(list, old, ReadyTradeStatus.REPLACED, "A newer read moved it", now);
        }
      }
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
      list.add(saved);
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
    while (list.size() > MAX_WAITING) {
      ArmedTrade oldest =
          list.stream().min(Comparator.comparing(ArmedTrade::createdAt)).orElseThrow();
      close(
          list,
          oldest,
          ReadyTradeStatus.REPLACED,
          "The trade map holds four; oldest gave way",
          now);
    }
    log.info("{} trade map: {} waiting", symbol, list.size());
    return List.copyOf(armed);
  }

  /**
   * The one side a read's map holds: the trade it takes now, else its strongest idea (the first on
   * a tie), or {@code null} when the read has neither.
   *
   * @param ideas the read's new ready trades
   * @param takenNow the side of the trade it takes now, or {@code null}
   * @return the side, or {@code null}
   */
  public static Direction side(List<ReadyTrade> ideas, Direction takenNow) {
    if (takenNow != null) {
      return takenNow;
    }
    ReadyTrade best = null;
    for (ReadyTrade idea : ideas) {
      if (best == null || idea.conviction() > best.conviction()) {
        best = idea;
      }
    }
    return best == null ? null : best.direction();
  }

  /**
   * Replaces every waiting ready trade with these, as before the trade map (ADR-0039).
   *
   * @param symbol instrument
   * @param sourceDecisionId the read that gave the ideas
   * @param ideas new ready trades
   * @param atr the entry chart's average range
   * @param price the price at arming
   * @return the trades armed now
   */
  public synchronized List<ArmedTrade> arm(
      String symbol, long sourceDecisionId, List<ReadyTrade> ideas, double atr, double price) {
    load();
    List<Long> all = waiting.getOrDefault(symbol, List.of()).stream().map(ArmedTrade::id).toList();
    return arm(symbol, sourceDecisionId, ideas, all, atr, price);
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
      } else if (t.triggeredBy(price) && t.chasedBy(price)) {
        close(
            list,
            t,
            ReadyTradeStatus.EXPIRED,
            "The price jumped to %s, a third of the way to TP1 past the trigger; not chasing"
                .formatted(price),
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
    // R07: a trade claimed as fired before a stop or crash, with no decision, gets one clear
    // ending. It is not fired again: the price that triggered it is old by now.
    try {
      int unacted = repository.markUnacted(clock.instant().minus(UNACTED_AFTER), UNACTED_NOTE);
      if (unacted > 0) {
        log.warn(
            "{} ready trade(s) reached their trigger but were never checked (app stopped or"
                + " failed); marked as not acted on",
            unacted);
      }
    } catch (RuntimeException e) {
      log.warn("Could not mark ready trades that were never acted on: {}", e.getMessage());
    }
  }
}
