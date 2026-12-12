package ai.tradepilot.context.orderbook;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/**
 * What the order book says about liquidity around the price (ADR-0047). Pure: built from levels,
 * unit-tested without the network.
 *
 * @param symbol instrument
 * @param mid middle of the best bid and ask
 * @param bandPct width of the counted band, percent each side
 * @param nearPct width of the near band, percent each side
 * @param bidsBand contracts resting on the bid side within the band
 * @param asksBand contracts resting on the ask side within the band
 * @param bidsNear contracts on the bid side within the near band
 * @param asksNear contracts on the ask side within the near band
 * @param bidWalls biggest bids within the band, biggest first
 * @param askWalls biggest asks within the band, biggest first
 */
public record Liquidity(
    String symbol,
    BigDecimal mid,
    BigDecimal bandPct,
    BigDecimal nearPct,
    BigDecimal bidsBand,
    BigDecimal asksBand,
    BigDecimal bidsNear,
    BigDecimal asksNear,
    List<Wall> bidWalls,
    List<Wall> askWalls) {

  /**
   * One price level.
   *
   * @param price the price
   * @param size contracts resting there
   */
  public record Level(BigDecimal price, BigDecimal size) {}

  /**
   * A big resting order.
   *
   * @param price the price
   * @param size contracts
   * @param multiple size as a multiple of the median level in the band
   */
  public record Wall(BigDecimal price, BigDecimal size, BigDecimal multiple) {}

  /**
   * Reads the book.
   *
   * @param symbol instrument
   * @param bids bid levels, any order
   * @param asks ask levels, any order
   * @param settings band widths and wall rules
   * @return the liquidity
   * @throws IllegalArgumentException when either side is empty
   */
  public static Liquidity of(
      String symbol, List<Level> bids, List<Level> asks, OrderBookSettings settings) {
    BigDecimal bestBid =
        bids.stream().map(Level::price).max(Comparator.naturalOrder()).orElseThrow(empty());
    BigDecimal bestAsk =
        asks.stream().map(Level::price).min(Comparator.naturalOrder()).orElseThrow(empty());
    BigDecimal mid = bestBid.add(bestAsk).divide(BigDecimal.TWO, 8, RoundingMode.HALF_UP);
    BigDecimal band = mid.multiply(settings.bandPct()).movePointLeft(2);
    BigDecimal near = mid.multiply(settings.nearPct()).movePointLeft(2);
    List<Level> bidBand = within(bids, mid, band);
    List<Level> askBand = within(asks, mid, band);
    List<BigDecimal> sizes = new ArrayList<>();
    bidBand.forEach(l -> sizes.add(l.size()));
    askBand.forEach(l -> sizes.add(l.size()));
    BigDecimal median = median(sizes);
    return new Liquidity(
        symbol,
        mid.setScale(2, RoundingMode.HALF_UP),
        settings.bandPct(),
        settings.nearPct(),
        sum(bidBand),
        sum(askBand),
        sum(within(bids, mid, near)),
        sum(within(asks, mid, near)),
        walls(bidBand, median, settings),
        walls(askBand, median, settings));
  }

  /**
   * Lines for the AI.
   *
   * @return two or three lines starting with {@code "- "}
   */
  public List<String> lines() {
    List<String> lines = new ArrayList<>();
    lines.add(
        f(
            "- order book (real market, within %s%% of %s): bids %s vs asks %s contracts%s;"
                + " within %s%%: bids %s vs asks %s%s",
            plain(bandPct),
            plain(mid),
            compact(bidsBand),
            compact(asksBand),
            tilt(bidsBand, asksBand),
            plain(nearPct),
            compact(bidsNear),
            compact(asksNear),
            tilt(bidsNear, asksNear)));
    if (!bidWalls.isEmpty()) {
      lines.add("- biggest resting bids (possible support): " + describe(bidWalls));
    }
    if (!askWalls.isEmpty()) {
      lines.add("- biggest resting asks (possible resistance): " + describe(askWalls));
    }
    return lines;
  }

  /** "3692.65 (11.8 points away, 4.1x a normal level)". */
  private String describe(List<Wall> walls) {
    return String.join(
        "; ",
        walls.stream()
            .map(w ->
                f(
                    "%s (%s points away, %sx a normal level)",
                    plain(w.price()),
                    plain(w.price().subtract(mid).abs().setScale(1, RoundingMode.HALF_UP)),
                    plain(w.multiple())))
            .toList());
  }

  /** " (asks 3.5x heavier)" when one side is at least 1.5 times the other. */
  private static String tilt(BigDecimal bids, BigDecimal asks) {
    if (bids.signum() == 0 || asks.signum() == 0) {
      return "";
    }
    BigDecimal ratio =
        bids.compareTo(asks) >= 0
            ? bids.divide(asks, 1, RoundingMode.HALF_UP)
            : asks.divide(bids, 1, RoundingMode.HALF_UP);
    if (ratio.compareTo(new BigDecimal("1.5")) < 0) {
      return " (balanced)";
    }
    return f(" (%s %sx heavier)", bids.compareTo(asks) >= 0 ? "bids" : "asks", plain(ratio));
  }

  /** Levels within a distance of the mid. */
  private static List<Level> within(List<Level> levels, BigDecimal mid, BigDecimal distance) {
    return levels.stream()
        .filter(
            l -> l.size().signum() > 0 && l.price().subtract(mid).abs().compareTo(distance) <= 0)
        .toList();
  }

  /** The biggest levels that are walls. */
  private static List<Wall> walls(List<Level> band, BigDecimal median, OrderBookSettings s) {
    if (median.signum() == 0) {
      return List.of();
    }
    return band.stream()
        .sorted(Comparator.comparing(Level::size).reversed())
        .map(l -> new Wall(l.price(), l.size(), l.size().divide(median, 1, RoundingMode.HALF_UP)))
        .filter(w -> w.multiple().compareTo(s.wallMultiple()) >= 0)
        .limit(s.walls())
        .toList();
  }

  /** Total size. */
  private static BigDecimal sum(List<Level> levels) {
    return levels.stream().map(Level::size).reduce(BigDecimal.ZERO, BigDecimal::add);
  }

  /** Median of sizes, zero for none. */
  private static BigDecimal median(List<BigDecimal> sizes) {
    if (sizes.isEmpty()) {
      return BigDecimal.ZERO;
    }
    List<BigDecimal> sorted = sizes.stream().sorted().toList();
    return sorted.get(sorted.size() / 2);
  }

  /** "8.3M", "12.5K", "940". */
  static String compact(BigDecimal value) {
    double v = value.doubleValue();
    if (v >= 1_000_000) {
      return f("%.1fM", v / 1_000_000);
    }
    if (v >= 1_000) {
      return f("%.1fK", v / 1_000);
    }
    return plain(value.setScale(0, RoundingMode.HALF_UP));
  }

  /** A decimal without exponent or trailing zeros. */
  private static String plain(BigDecimal value) {
    return value.stripTrailingZeros().toPlainString();
  }

  /** Formats with a fixed locale. */
  private static String f(String pattern, Object... args) {
    return String.format(Locale.ROOT, pattern, args);
  }

  /** The error for an empty side. */
  private static java.util.function.Supplier<IllegalArgumentException> empty() {
    return () -> new IllegalArgumentException("order book side is empty");
  }
}
