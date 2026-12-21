package ai.tradepilot.signal.mylevels;

import ai.tradepilot.common.exchange.ExchangeOwner;
import ai.tradepilot.marketdata.MarketDataProperties;
import java.math.BigDecimal;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/**
 * Draws, moves and removes the trader's chart levels (ADR-0111) and keeps the in-memory book the
 * price watcher reads in step with the table. Only followed instruments are allowed, at most {@link
 * #MAX_PER_INSTRUMENT} levels each, so the alert list and the AI's prompt stay short.
 */
@Service
public class UserLevelService {

  /** Most levels on one instrument. */
  public static final int MAX_PER_INSTRUMENT = 10;

  /** Longest label. */
  public static final int MAX_NOTE = 60;

  private static final Logger log = LoggerFactory.getLogger(UserLevelService.class);

  private final UserLevelRepository repository;
  private final UserLevelBook book;
  private final ExchangeOwner owner;
  private final MarketDataProperties markets;
  private final Clock clock;

  /**
   * @param repository stored levels
   * @param book in-memory copy for the price watcher
   * @param owner whose levels steer the AI and send alerts (ADR-0071)
   * @param markets the followed instruments
   * @param clock time source
   */
  public UserLevelService(
      UserLevelRepository repository,
      UserLevelBook book,
      ExchangeOwner owner,
      MarketDataProperties markets,
      Clock clock) {
    this.repository = repository;
    this.book = book;
    this.owner = owner;
    this.markets = markets;
    this.clock = clock;
  }

  /**
   * A trader's levels, on one instrument or all.
   *
   * @param userId the trader
   * @param symbol instrument, or {@code null} for all
   * @return the levels by instrument then price
   */
  public List<UserLevel> list(UUID userId, String symbol) {
    List<UserLevel> all = repository.findAll(userId);
    if (symbol == null || symbol.isBlank()) {
      return all;
    }
    String wanted = normalise(symbol);
    return all.stream().filter(l -> l.symbol().equals(wanted)).toList();
  }

  /**
   * Draws a new level.
   *
   * @param userId the trader
   * @param symbol a followed instrument
   * @param price above zero
   * @param note label, optional
   * @return the stored level
   * @throws IllegalArgumentException with a plain message for a bad instrument, price or label, or
   *     when the instrument already has {@link #MAX_PER_INSTRUMENT} levels
   */
  public UserLevel add(UUID userId, String symbol, BigDecimal price, String note) {
    String s = followed(symbol);
    BigDecimal p = validPrice(price);
    String n = cleanNote(note);
    if (repository.count(userId, s) >= MAX_PER_INSTRUMENT) {
      throw new IllegalArgumentException(
          "You can draw up to %d levels on one chart. Remove one first."
              .formatted(MAX_PER_INSTRUMENT));
    }
    UserLevel level = repository.insert(userId, s, p, n, clock.instant());
    log.info("Level drawn on {} at {} by {}", s, p.toPlainString(), userId);
    refresh(userId);
    return level;
  }

  /**
   * Moves or relabels a level. A moved level can alert again straight away.
   *
   * @param userId the trader
   * @param id the level
   * @param price the new price, above zero
   * @param note the new label, optional
   * @return the level after the change
   * @throws NoSuchElementException when the level is not theirs or does not exist
   * @throws IllegalArgumentException for a bad price or label
   */
  public UserLevel move(UUID userId, long id, BigDecimal price, String note) {
    BigDecimal p = validPrice(price);
    UserLevel level =
        repository
            .update(userId, id, p, cleanNote(note), clock.instant())
            .orElseThrow(() -> new NoSuchElementException("No level " + id));
    log.info("Level {} on {} moved to {}", id, level.symbol(), p.toPlainString());
    refresh(userId);
    return level;
  }

  /**
   * Removes a level.
   *
   * @param userId the trader
   * @param id the level
   * @return {@code true} when one was removed
   */
  public boolean remove(UUID userId, long id) {
    boolean removed = repository.delete(userId, id);
    if (removed) {
      log.info("Level {} removed by {}", id, userId);
      refresh(userId);
    }
    return removed;
  }

  /** Fills the book from the table once the app is up. */
  @EventListener(ApplicationReadyEvent.class)
  public void loadBook() {
    owner
        .id()
        .ifPresentOrElse(this::refresh, () -> log.info("No exchange owner: chart levels off"));
  }

  /**
   * Stores when price reached a level, on its own thread so the feed is never held up.
   *
   * @param event the touch
   */
  @Async
  @EventListener
  public void onReached(UserLevelReachedEvent event) {
    try {
      repository.markReached(event.level().id(), event.at());
    } catch (RuntimeException e) {
      log.warn("Could not store the touch of level {}: {}", event.level().id(), e.getMessage());
    }
  }

  /** Reloads the book when the levels changed are the owner's. */
  private void refresh(UUID userId) {
    if (!owner.is(userId)) {
      return;
    }
    List<UserLevel> all = repository.findAll(userId);
    book.replace(all);
    log.debug("Chart levels in memory: {}", all.size());
  }

  /** Upper-cases a symbol and requires a followed instrument. */
  private String followed(String symbol) {
    String s = normalise(symbol);
    if (!markets.symbols().contains(s)) {
      throw new IllegalArgumentException("Levels can only be drawn on " + markets.symbols());
    }
    return s;
  }

  /** Requires a price above zero. */
  private static BigDecimal validPrice(BigDecimal price) {
    if (price == null || price.signum() <= 0) {
      throw new IllegalArgumentException("The level's price must be above zero");
    }
    return price.stripTrailingZeros();
  }

  /** Trims a label to one line; blank becomes none; too long is refused. */
  static String cleanNote(String note) {
    if (note == null) {
      return null;
    }
    String n = note.replaceAll("[\\r\\n\\t]+", " ").strip();
    if (n.isEmpty()) {
      return null;
    }
    if (n.length() > MAX_NOTE) {
      throw new IllegalArgumentException(
          "A label can be at most %d characters".formatted(MAX_NOTE));
    }
    return n;
  }

  /** Upper case, trimmed. */
  private static String normalise(String symbol) {
    return symbol == null ? "" : symbol.trim().toUpperCase(Locale.ROOT);
  }
}
