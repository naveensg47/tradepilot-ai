package ai.tradepilot.context.closed;

import ai.tradepilot.context.stories.NewsStories;
import ai.tradepilot.context.stories.NewsStory;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import org.springframework.stereotype.Service;

/**
 * Answers "what happened while this market was shut, and how will it open?" (ADR-0212): the big
 * stories since its close, how other markets moved since, and, where past openings gave a reliable
 * answer, the likely side and size of the opening. For information only; no trade reads it.
 */
@Service
public class ClosedMarketNews {

  /** With every market open, stories of the last hours are shown. */
  static final Duration RECENT = Duration.ofHours(12);

  /** A newest price older than this means that market is shut itself. */
  static final Duration FRESH = Duration.ofHours(2);

  /** Smaller expected openings were not judged in the study, so they are called unclear. */
  static final double WORTH_NAMING = 0.3;

  /** Stories shown. */
  private static final int STORIES = 3;

  private static final ZoneId NEW_YORK = ZoneId.of("America/New_York");
  private static final LocalTime US_FUTURES_OPEN = LocalTime.of(18, 0);

  private final List<ClosedMarketSource> sources;
  private final WorldPrices prices;
  private final NewsStories stories;
  private final Clock clock;

  /**
   * @param sources the markets' hours
   * @param prices markets that kept trading
   * @param stories big stories
   * @param clock time source
   */
  public ClosedMarketNews(
      List<ClosedMarketSource> sources, WorldPrices prices, NewsStories stories, Clock clock) {
    this.sources = List.copyOf(sources);
    this.prices = prices;
    this.stories = stories;
    this.clock = clock;
  }

  /**
   * One other market since a close.
   *
   * @param market the market
   * @param percent its move
   * @param trading whether it trades now; if not, the news may not be in its price
   */
  public record Moved(WorldMarket market, double percent, boolean trading) {}

  /** The likely side of an opening. */
  public enum Side {
    /** Above the last close. */
    HIGHER,
    /** Below it. */
    LOWER,
    /** Too small to name a side. */
    UNCLEAR
  }

  /**
   * The likely opening.
   *
   * @param side above or below the last close
   * @param percent expected distance from the last close
   * @param right past openings on the expected side
   * @param judged past openings judged
   */
  public record Opening(Side side, double percent, int right, int judged) {}

  /**
   * One shut market.
   *
   * @param market the market and its hours
   * @param moves other markets since its close
   * @param opening the likely opening, or {@code null} when nothing reliable can be said now
   * @param clearerAt when US share futures trade again and an answer becomes possible, or {@code
   *     null} when that does not apply
   */
  public record Shut(ClosedMarket market, List<Moved> moves, Opening opening, Instant clearerAt) {}

  /**
   * Everything of one moment.
   *
   * @param since stories from this moment on
   * @param stories big stories, the biggest first
   * @param shut the shut markets
   */
  public record View(Instant since, List<NewsStory> stories, List<Shut> shut) {}

  /**
   * What happened for some markets.
   *
   * @param keys the markets asked about, by key
   * @return stories since the earliest close among them, or of the last hours when all are open
   */
  public View of(List<String> keys) {
    Instant now = clock.instant();
    List<ClosedMarket> closed =
        sources.stream()
            .flatMap(s -> s.closedAt(now).stream())
            .filter(m -> keys.contains(m.key()))
            .toList();
    Instant recent = now.minus(RECENT);
    Instant since =
        closed.stream()
            .map(ClosedMarket::closedAt)
            .filter(t -> t.isBefore(recent))
            .min(Instant::compareTo)
            .orElse(recent);
    return new View(
        since, stories.since(since, STORIES), closed.stream().map(m -> shut(m, now)).toList());
  }

  /** Looks at one shut market. */
  private Shut shut(ClosedMarket market, Instant now) {
    List<Moved> moves =
        Arrays.stream(WorldMarket.values())
            .map(w ->
                prices
                    .since(w, market.closedAt())
                    .map(m -> new Moved(w, m.percent(), m.at().isAfter(now.minus(FRESH))))
                    .orElse(null))
            .filter(Objects::nonNull)
            .toList();
    if (market.follows() == null) {
      return new Shut(market, moves, null, null);
    }
    Optional<Moved> us = moves.stream().filter(m -> m.market() == WorldMarket.US_SHARES).findAny();
    if (us.isEmpty() || !us.get().trading()) {
      Instant clearer = usFuturesOpen(now);
      return new Shut(market, moves, null, clearer.isBefore(market.opensAt()) ? clearer : null);
    }
    return new Shut(market, moves, opening(us.get().percent(), market.follows()), null);
  }

  /** The likely opening from the move of US share futures. */
  private static Opening opening(double futures, ClosedMarket.Follows follows) {
    double expected = futures * follows.share();
    Side side =
        Math.abs(expected) < WORTH_NAMING ? Side.UNCLEAR : expected > 0 ? Side.HIGHER : Side.LOWER;
    return new Opening(side, expected, follows.right(), follows.judged());
  }

  /** The next time US futures open: 18:00 New York time, Sunday to Thursday. */
  static Instant usFuturesOpen(Instant now) {
    ZonedDateTime next = now.atZone(NEW_YORK).with(US_FUTURES_OPEN);
    while (!next.toInstant().isAfter(now)
        || next.getDayOfWeek() == DayOfWeek.FRIDAY
        || next.getDayOfWeek() == DayOfWeek.SATURDAY) {
      next = next.plusDays(1);
    }
    return next.toInstant();
  }
}
