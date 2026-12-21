package ai.tradepilot.signal.mylevels;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.OptionalDouble;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.stereotype.Component;

/**
 * The exchange owner's chart levels in memory (ADR-0111), so the live-price watcher can check them
 * many times a second without the database. {@link UserLevelService} refills it whenever a level is
 * drawn, moved or removed.
 *
 * <p>A level is <b>reached</b> when one price is on one side of it and the next price is on it or
 * past it. After a touch the level stays quiet for {@link #QUIET}, so price chopping around it
 * sends one alert, not dozens.
 */
@Component
public class UserLevelBook {

  /** Time a level stays quiet after it was reached. */
  public static final Duration QUIET = Duration.ofMinutes(30);

  private final Map<String, List<UserLevel>> levels = new ConcurrentHashMap<>();
  private final Map<String, Double> lastPrice = new ConcurrentHashMap<>();

  /**
   * Replaces every level with the given ones.
   *
   * @param all the owner's levels
   */
  public synchronized void replace(List<UserLevel> all) {
    levels.clear();
    for (UserLevel l : all) {
      levels.computeIfAbsent(l.symbol(), s -> new ArrayList<>()).add(l);
    }
  }

  /**
   * The levels on one instrument.
   *
   * @param symbol instrument
   * @return the levels, possibly none
   */
  public List<UserLevel> levels(String symbol) {
    return List.copyOf(levels.getOrDefault(symbol, List.of()));
  }

  /**
   * The newest live price seen for an instrument.
   *
   * @param symbol instrument
   * @return the price, or empty before the first one
   */
  public OptionalDouble lastPrice(String symbol) {
    Double p = lastPrice.get(symbol);
    return p == null ? OptionalDouble.empty() : OptionalDouble.of(p);
  }

  /**
   * Checks a new price against the instrument's levels.
   *
   * @param symbol instrument
   * @param price the new price
   * @param now when it arrived
   * @return the levels reached by this price, as they were before the touch
   */
  public synchronized List<UserLevelReachedEvent> onPrice(
      String symbol, double price, Instant now) {
    Double previous = lastPrice.put(symbol, price);
    List<UserLevel> list = levels.get(symbol);
    if (previous == null || list == null || previous == price) {
      return List.of();
    }
    List<UserLevelReachedEvent> reached = new ArrayList<>();
    for (int i = 0; i < list.size(); i++) {
      UserLevel l = list.get(i);
      double at = l.price().doubleValue();
      boolean up = previous < at && price >= at;
      boolean down = previous > at && price <= at;
      if (!(up || down) || quiet(l, now)) {
        continue;
      }
      reached.add(new UserLevelReachedEvent(l, price, up, now));
      list.set(i, l.reachedAt(now));
    }
    return reached;
  }

  /** {@code true} while a level is quiet after its last touch. */
  private static boolean quiet(UserLevel l, Instant now) {
    return l.lastReachedAt() != null && now.isBefore(l.lastReachedAt().plus(QUIET));
  }

  /**
   * Distance from the newest price to a level, positive when the level is above.
   *
   * @param level the level
   * @return the distance, or empty before the first price
   */
  public OptionalDouble distance(UserLevel level) {
    OptionalDouble p = lastPrice(level.symbol());
    return p.isEmpty()
        ? OptionalDouble.empty()
        : OptionalDouble.of(
            level.price().subtract(BigDecimal.valueOf(p.getAsDouble())).doubleValue());
  }
}
