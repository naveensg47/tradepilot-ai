package ai.tradepilot.indexes;

import ai.tradepilot.context.closed.ClosedMarket;
import ai.tradepilot.context.closed.ClosedMarket.Follows;
import ai.tradepilot.context.closed.ClosedMarketSource;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Nifty and Sensex outside trading hours, every night included (ADR-0212). About a third of the
 * move of US share futures since their close shows in their opening.
 */
@Component
public class IndexesClosed implements ClosedMarketSource {

  /**
   * From two years of hourly prices to January 2027: the first half chose the share, the second
   * half counted the openings expected to be at least 0.3% away.
   */
  private static final Map<String, Follows> FOLLOWS =
      Map.of("NIFTY50", new Follows(0.32, 41, 50), "SENSEX", new Follows(0.31, 37, 48));

  private final IndexSettings settings;
  private final TradingDays days;

  /**
   * @param settings the indexes and the exchanges' holidays
   */
  public IndexesClosed(IndexSettings settings) {
    this.settings = settings;
    this.days = new TradingDays(settings.holidays());
  }

  /** {@inheritDoc} */
  @Override
  public List<ClosedMarket> closedAt(Instant now) {
    if (days.isOpen(now)) {
      return List.of();
    }
    LocalDate last = now.atZone(TradingDays.INDIA).toLocalDate();
    while (!days.isTradingDay(last) || now.isBefore(closeOf(last))) {
      last = last.minusDays(1);
    }
    LocalDate day = last;
    return settings.markets().stream()
        .map(m ->
            new ClosedMarket(
                m.key(), m.name(), closeOf(day), days.nextOpen(day), FOLLOWS.get(m.key())))
        .toList();
  }

  /** The end of trading on a day. */
  private static Instant closeOf(LocalDate day) {
    return day.atTime(TradingDays.CLOSE).atZone(TradingDays.INDIA).toInstant();
  }
}
