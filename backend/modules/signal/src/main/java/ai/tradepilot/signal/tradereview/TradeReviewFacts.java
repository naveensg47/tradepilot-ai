package ai.tradepilot.signal.tradereview;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.context.calendar.EventCalendar;
import ai.tradepilot.marketdata.CandleFeed;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Writes down one closed trade for its review (ADR-0135): the plan and why it was made, what the
 * price did before, during and right after it, each step of the trade, big news, and the result.
 */
@Component
public class TradeReviewFacts {

  private static final Logger log = LoggerFactory.getLogger(TradeReviewFacts.class);

  /** Most candles listed for the time the trade was open; longer trades get bigger candles. */
  static final int DURING = 40;

  /** Candles listed before the entry, and at most after the exit. */
  static final int BEFORE = 12;

  /** Newest steps of the trade listed. */
  private static final int MAX_STEPS = 25;

  private static final Duration AROUND = Duration.ofHours(1);
  private static final List<Timeframe> SIZES =
      List.of(Timeframe.M1, Timeframe.M5, Timeframe.M15, Timeframe.H1, Timeframe.H4, Timeframe.D1);
  private static final DateTimeFormatter WHEN =
      DateTimeFormatter.ofPattern("MMM d HH:mm", Locale.ENGLISH).withZone(ZoneOffset.UTC);

  private final CandleFeed feed;
  private final EventCalendar calendar;

  /**
   * @param feed real-market candles
   * @param calendar high-impact news times
   */
  public TradeReviewFacts(CandleFeed feed, EventCalendar calendar) {
    this.feed = feed;
    this.calendar = calendar;
  }

  /**
   * Writes the facts.
   *
   * @param t the trade
   * @param steps its audit log
   * @param during what the price did while it was open, or {@code null} when not measured
   * @param now the moment
   * @return the facts
   */
  public String write(
      ClosedTrade t, List<TradeReviewRepository.Step> steps, PricePath.During during, Instant now) {
    StringBuilder text = new StringBuilder(8192);
    part(text, "The trade", () -> trade(t, during));
    part(text, "What you wrote when you planned it", () -> plan(t));
    part(
        text,
        "What happened, step by step (testnet prices here can differ a little from the candles)",
        () -> steps(steps));
    Timeframe size = size(t);
    part(
        text,
        size.code() + " candles, oldest first (time O/H/L/C volume)",
        () -> candles(t, size, now));
    part(text, "High-impact news from an hour before the entry to the exit", () -> news(t));
    return text.toString();
  }

  /** The numbers. */
  private static String trade(ClosedTrade t, PricePath.During during) {
    StringBuilder text = new StringBuilder(768);
    line(text, "market", t.symbol());
    line(
        text,
        "side and setup",
        (t.direction() == Direction.LONG ? "buy" : "sell")
            + (t.setupType() == null ? "" : ", " + t.setupType())
            + (t.tradeType() == null ? "" : ", " + t.tradeType().toLowerCase(Locale.ROOT)));
    line(
        text,
        "open",
        "%s to %s (%d minutes)"
            .formatted(
                WHEN.format(t.openedAt()),
                WHEN.format(t.closedAt()),
                Duration.between(t.openedAt(), t.closedAt()).toMinutes()));
    line(
        text,
        "entry %s, exit %s".formatted(plain(t.entry()), plain(t.exit())),
        points(t.points()) + " points");
    line(
        text,
        "stop at the start",
        "%s, %s points from the entry"
            .formatted(plain(t.stop()), points(t.gain(t.entry(), t.stop()).abs())));
    if (t.target1() != null) {
      line(
          text,
          "target 1",
          "%s, %s points from the entry, %s"
              .formatted(
                  plain(t.target1()),
                  points(t.gain(t.entry(), t.target1())),
                  t.target1Hit() ? "reached" : "not reached"));
    }
    if (during != null) {
      line(text, "best while open", points(during.best()) + " points in its favour");
      line(text, "worst while open", points(during.worst()) + " points against it");
    }
    line(text, "closed by", t.exitReason());
    line(
        text,
        "result",
        "$%s after $%s fees%s"
            .formatted(
                money(t.pnl()),
                t.fees() == null ? "unknown" : money(t.fees()),
                t.riskAmount() == null ? "" : ", $" + money(t.riskAmount()) + " was at risk"));
    return text.toString();
  }

  /** The AI's words at the plan. */
  private static String plan(ClosedTrade t) {
    StringBuilder text = new StringBuilder(512);
    line(text, "summary", t.summary());
    line(text, "reasoning", t.reasoning());
    line(text, "wrong if", t.invalidation());
    return text.toString();
  }

  /** The newest steps, oldest first. */
  private static String steps(List<TradeReviewRepository.Step> steps) {
    StringBuilder text = new StringBuilder(1024);
    steps
        .subList(Math.max(0, steps.size() - MAX_STEPS), steps.size())
        .forEach(s -> line(text, WHEN.format(s.at()), s.text()));
    return text.toString();
  }

  /** Candles around the trade, with marks at the entry and the exit. */
  private String candles(ClosedTrade t, Timeframe size, Instant now) {
    Instant from = size.floor(t.openedAt()).minus(size.duration().multipliedBy(BEFORE));
    Instant until = size.floor(t.closedAt()).plus(size.duration().multipliedBy(BEFORE));
    StringBuilder text = new StringBuilder(4096);
    boolean entered = false;
    boolean left = false;
    for (Candle c : feed.candles(t.symbol(), size, from, until.isBefore(now) ? until : now)) {
      if (!entered && c.closeTime().isAfter(t.openedAt())) {
        text.append("- (entry in the next candle)\n");
        entered = true;
      }
      if (!left && c.closeTime().isAfter(t.closedAt())) {
        text.append("- (exit in the next candle)\n");
        left = true;
      }
      line(
          text,
          WHEN.format(c.openTime()),
          "%s/%s/%s/%s %s"
              .formatted(
                  plain(c.open()),
                  plain(c.high()),
                  plain(c.low()),
                  plain(c.close()),
                  plain(c.volume())));
    }
    return text.toString();
  }

  /** Big news around the trade. */
  private String news(ClosedTrade t) {
    StringBuilder text = new StringBuilder(256);
    calendar
        .highImpactBetween(t.openedAt().minus(AROUND), t.closedAt())
        .forEach(
            e -> line(text, WHEN.format(e.eventTime()), e.title().replaceAll("[\\r\\n<>`]+", " ")));
    return text.toString();
  }

  /** The smallest candle that shows the open time in at most {@link #DURING} candles. */
  static Timeframe size(ClosedTrade t) {
    Duration open = Duration.between(t.openedAt(), t.closedAt());
    return SIZES.stream()
        .filter(s -> s.duration().multipliedBy(DURING).compareTo(open) >= 0)
        .findFirst()
        .orElse(Timeframe.D1);
  }

  /** Adds one titled part; a failure is logged and shown as missing, never thrown. */
  private static void part(StringBuilder text, String title, Supplier<String> body) {
    text.append('\n').append(title).append(":\n");
    try {
      String lines = body.get();
      text.append(lines == null || lines.isBlank() ? "- none\n" : lines.strip() + "\n");
    } catch (RuntimeException e) {
      log.warn("Trade review: \"{}\" unavailable: {}", title, e.getMessage());
      text.append("- could not be read\n");
    }
  }

  /** Adds a labelled line when there is something to say. */
  private static void line(StringBuilder text, String label, String value) {
    if (value != null && !value.isBlank()) {
      text.append("- ").append(label).append(": ").append(value.strip()).append('\n');
    }
  }

  private static String points(BigDecimal value) {
    return TradeLessons.points(value);
  }

  /** Dollars with two decimals. */
  private static String money(BigDecimal value) {
    return value.setScale(2, RoundingMode.HALF_UP).toPlainString();
  }

  /** A price without trailing zeros. */
  private static String plain(BigDecimal price) {
    return price.stripTrailingZeros().toPlainString();
  }
}
