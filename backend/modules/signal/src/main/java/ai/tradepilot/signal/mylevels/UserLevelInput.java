package ai.tradepilot.signal.mylevels;

import ai.tradepilot.context.inputs.MarketInput;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.OptionalDouble;
import org.springframework.stereotype.Component;

/**
 * Puts the trader's chart levels into the AI's market read (ADR-0111), one line each, for example
 * {@code - Your level at 2650.5 ("last week's high"): 12.3 above the price}. Nearest first, so the
 * levels that matter now come first. The AI weighs them like any key level; they are never orders.
 */
@Component
public class UserLevelInput implements MarketInput {

  private final UserLevelBook book;

  /**
   * @param book the owner's levels in memory
   */
  public UserLevelInput(UserLevelBook book) {
    this.book = book;
  }

  /** {@inheritDoc} */
  @Override
  public String name() {
    return "your levels";
  }

  /** {@inheritDoc} */
  @Override
  public List<String> lines(String symbol, Instant now) {
    List<UserLevel> levels = new ArrayList<>(book.levels(symbol));
    if (levels.isEmpty()) {
      return List.of();
    }
    OptionalDouble price = book.lastPrice(symbol);
    if (price.isPresent()) {
      double p = price.getAsDouble();
      levels.sort(Comparator.comparingDouble(l -> Math.abs(l.price().doubleValue() - p)));
    }
    List<String> lines = new ArrayList<>(levels.size());
    for (UserLevel l : levels) {
      StringBuilder line = new StringBuilder("- Your level at ").append(plain(l.price()));
      if (l.note() != null) {
        line.append(" (\"").append(l.note().replace('"', '\'')).append("\")");
      }
      OptionalDouble d = book.distance(l);
      if (d.isPresent()) {
        double gap = d.getAsDouble();
        line.append(
            gap == 0
                ? ": at the price"
                : String.format(
                    Locale.ROOT,
                    ": %s %s the price",
                    trim(Math.abs(gap)),
                    gap > 0 ? "above" : "below"));
      }
      lines.add(line.append(" (drawn by the trader)").toString());
    }
    return lines;
  }

  /** A price without trailing zeros. */
  private static String plain(BigDecimal price) {
    return price.stripTrailingZeros().toPlainString();
  }

  /** A distance with at most two decimals. */
  private static String trim(double value) {
    return plain(BigDecimal.valueOf(value).setScale(2, java.math.RoundingMode.HALF_UP));
  }
}
