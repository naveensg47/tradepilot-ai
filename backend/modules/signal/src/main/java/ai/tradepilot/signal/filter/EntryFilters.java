package ai.tradepilot.signal.filter;

import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.TradingStyle;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * The entry filters behind one door (Facade pattern, ADR-0033), so the decision pipeline and
 * "Analyse now" apply exactly the same rules: busy hours first (no candles needed), then the big
 * picture once code has a direction. A reading failure never blocks silently: it is logged and the
 * check counts the big picture as mixed.
 */
@Component
public class EntryFilters {

  private static final Logger log = LoggerFactory.getLogger(EntryFilters.class);

  private final BigPictureReader reader;
  private final BigPictureSettings bigPicture;
  private final BusyHours busyHours;

  /**
   * @param reader reads the bigger trend
   * @param bigPicture which styles the big picture blocks
   * @param busyHours the busy sessions
   */
  public EntryFilters(BigPictureReader reader, BigPictureSettings bigPicture, BusyHours busyHours) {
    this.reader = reader;
    this.bigPicture = bigPicture;
    this.busyHours = busyHours;
  }

  /**
   * Filters that never block and read nothing, for callers and tests that predate them.
   *
   * @return filters switched off
   */
  public static EntryFilters off() {
    BigPictureSettings none = new BigPictureSettings(false, Set.of(), List.of(), 20, 50, 250);
    return new EntryFilters(
        new BigPictureReader(null, none),
        none,
        new BusyHours(new BusyHoursSettings(false, Set.of(), List.of())));
  }

  /**
   * Returns why a trade of this style waits for busy hours now, or empty.
   *
   * @param style the instrument's trading style
   * @param at the moment
   * @return the plain reason, or empty
   */
  public Optional<String> quietReason(TradingStyle style, Instant at) {
    return busyHours.quietReason(style, at);
  }

  /**
   * Reads the big picture for the badge and the check. Returns empty when no sizes are configured.
   *
   * @param symbol instrument symbol
   * @param at the moment
   * @return the big picture, or empty
   */
  public Optional<BigPicture> bigPicture(String symbol, Instant at) {
    if (bigPicture.timeframes().isEmpty()) {
      return Optional.empty();
    }
    try {
      return Optional.of(reader.read(symbol, at));
    } catch (RuntimeException e) {
      log.warn("Big picture of {} unavailable: {}", symbol, e.getMessage());
      return Optional.of(BigPicture.of(List.of()));
    }
  }

  /**
   * The big-picture check for a price action setup (ADR-0035). Lighter than {@link
   * #bigPictureConflict}: a sweep or a structure turn is a reversal by nature and is never blocked,
   * and a mixed picture blocks nothing, because levels and candles decide in a mixed market. Only a
   * continuation-type setup straight against an agreed bigger trend is held back.
   *
   * @param style the instrument's trading style
   * @param direction the setup's direction
   * @param picture the big picture, or {@code null} when not read
   * @param reversal {@code true} for a sweep or a structure turn
   * @return why the setup is held back, or empty
   */
  public Optional<String> priceActionConflict(
      TradingStyle style, Direction direction, BigPicture picture, boolean reversal) {
    if (reversal || !bigPicture.blocks(style) || picture == null) {
      return Optional.empty();
    }
    Trend against = direction == Direction.LONG ? Trend.DOWN : Trend.UP;
    if (picture.overall() != against) {
      return Optional.empty();
    }
    return Optional.of(
        "Big picture is %s (%s), so no %s against it"
            .formatted(
                picture.overall().plain(),
                picture.plain(),
                direction == Direction.LONG ? "buy" : "sell"));
  }

  /**
   * Returns why a trade goes against the big picture, or empty when it may go ahead (also when the
   * style is not checked or the check is off).
   *
   * @param style the instrument's trading style
   * @param direction the trade's direction
   * @param picture the big picture, {@code null} when not read
   * @return the plain reason, or empty
   */
  public Optional<String> bigPictureConflict(
      TradingStyle style, Direction direction, BigPicture picture) {
    if (!bigPicture.blocks(style) || picture == null || picture.agrees(direction)) {
      return Optional.empty();
    }
    String way = direction == Direction.LONG ? "buy" : "sell";
    String detail =
        picture.overall() == Trend.MIXED
            ? "Big picture is mixed (%s), so no %s scalp: scalps only go with the bigger trend"
                .formatted(picture.plain(), way)
            : "Big picture is %s (%s), so no %s scalp against it"
                .formatted(picture.overall().plain(), picture.plain(), way);
    return Optional.of(detail);
  }
}
