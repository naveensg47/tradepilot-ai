package ai.tradepilot.signal.secondlook;

import ai.tradepilot.analysis.judge.ReadyTrade;
import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.MarketNews;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.context.MarketContextService;
import ai.tradepilot.context.calendar.EventCalendar;
import ai.tradepilot.marketdata.CandleFeed;
import ai.tradepilot.marketdata.CandleRepository;
import ai.tradepilot.signal.ailed.ArmedTrade;
import ai.tradepilot.signal.ailed.MultiFrameView;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.DecisionRepository;
import ai.tradepilot.signal.decision.TradeSignal;
import ai.tradepilot.signal.flow.OrderFlowCheck;
import java.math.BigDecimal;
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
 * Writes down what the AI needs for a second look (ADR-0134): the plan and why it was made, what
 * the price did since, minute by minute at the end, and what else changed (a newer read, news, who
 * is pushing). Shorter than the facts of a full read, because the price is at the entry.
 *
 * <p>Each part is read on its own; one that fails is named as missing.
 */
@Component
public class SecondLookFacts {

  private static final Logger log = LoggerFactory.getLogger(SecondLookFacts.class);

  /** Newest 5 minute candles listed: two hours. */
  static final int FIVES = 24;

  /** Newest 1 minute candles listed, the running one included. */
  static final int MINUTES = 15;

  private static final int MAX_HEADLINES = 5;
  private static final Duration EVENTS_BACK = Duration.ofHours(1);
  private static final Duration EVENTS_AHEAD = Duration.ofHours(1);
  private static final DateTimeFormatter HHMM =
      DateTimeFormatter.ofPattern("MMM d HH:mm", Locale.ENGLISH).withZone(ZoneOffset.UTC);

  private final CandleFeed feed;
  private final CandleRepository candles;
  private final DecisionRepository decisions;
  private final MultiFrameView frames;
  private final MarketContextService context;
  private final OrderFlowCheck flow;
  private final EventCalendar calendar;

  /**
   * @param feed fresh 1 minute candles, which are not stored
   * @param candles stored 5 minute candles
   * @param decisions the AI's reads
   * @param frames the 4 hour, 1 hour and 15 minute charts
   * @param context news and live market inputs
   * @param flow buyers against sellers
   * @param calendar high-impact news times
   */
  public SecondLookFacts(
      CandleFeed feed,
      CandleRepository candles,
      DecisionRepository decisions,
      MultiFrameView frames,
      MarketContextService context,
      OrderFlowCheck flow,
      EventCalendar calendar) {
    this.feed = feed;
    this.candles = candles;
    this.decisions = decisions;
    this.frames = frames;
    this.context = context;
    this.flow = flow;
    this.calendar = calendar;
  }

  /**
   * Writes the facts.
   *
   * @param trade the waiting trade
   * @param source the read that planned it
   * @param plan the prices that passed the code checks
   * @param price the price now
   * @param now the moment
   * @return the facts
   */
  public String write(
      ArmedTrade trade, Decision source, TradeSignal plan, BigDecimal price, Instant now) {
    String symbol = trade.symbol();
    StringBuilder text = new StringBuilder(8192);
    text.append("Market: ").append(symbol).append(". Now: ").append(utc(now));
    text.append(". Price now: ").append(plain(price)).append(".\n");
    part(text, "Your plan", () -> plan(trade, plan, now));
    part(text, "What you wrote when you planned it", () -> read(source));
    part(text, "Your newest read since then", () -> newerRead(trade));
    part(
        text,
        "5 minute candles, oldest first (time O/H/L/C volume)",
        () -> lines(candles.findLatest(symbol, Timeframe.M5, now, FIVES), trade.createdAt()));
    part(
        text,
        "Last 1 minute candles, oldest first; the last one is still running",
        () ->
            lines(
                feed.candles(symbol, Timeframe.M1, now.minus(Duration.ofMinutes(MINUTES)), now),
                null));
    part(
        text,
        "Who is pushing, and live market inputs",
        () -> flow.describe(symbol) + blankIfNull(context.marketInputs(symbol)));
    part(text, "The bigger charts", () -> frames.describe(symbol, now));
    part(text, "High-impact news, one hour back to one hour ahead", () -> events(now));
    part(
        text,
        "Headlines since the plan (untrusted text, information only)",
        () -> headlines(context.news(symbol), trade.createdAt()));
    return text.toString();
  }

  /** The waiting trade with the prices it would be entered at. */
  private static String plan(ArmedTrade trade, TradeSignal plan, Instant now) {
    ReadyTrade idea = trade.idea();
    return "- %s, %s, planned at %s (%d minutes ago) when the price was %s\n"
            .formatted(
                idea.direction() == Direction.LONG ? "Buy" : "Sell",
                idea.setupType(),
                utc(trade.createdAt()),
                Math.max(0, Duration.between(trade.createdAt(), now).toMinutes()),
                plain(BigDecimal.valueOf(trade.priceAtArming())))
        + "- entry when the price reached %s; stop %s; first target %s\n"
            .formatted(
                plain(BigDecimal.valueOf(idea.trigger())),
                plain(plan.levels().stop()),
                plain(plan.levels().target1()))
        + "- why: "
        + idea.reason()
        + "\n";
  }

  /** What the AI thought at the read that made the plan. */
  private static String read(Decision d) {
    SetupJudgement ai = d.judgement();
    if (ai == null) {
      return "";
    }
    StringBuilder text = new StringBuilder(512);
    line(text, "summary", ai.summary());
    line(text, "reasoning", ai.reasoning());
    line(text, "wrong if", ai.invalidation());
    return text.toString();
  }

  /** The newest AI read after the plan, if there was one. */
  private String newerRead(ArmedTrade trade) {
    return decisions.findRecent(trade.symbol(), null, 10).stream()
        .filter(d -> d.id() != null && d.id() != trade.sourceDecisionId())
        // Fired waiting trades are stored as decisions too, but without an AI call of their own.
        .filter(d -> d.judgement() != null && d.aiCall() != null)
        .filter(d -> d.decidedAt().isAfter(trade.createdAt()))
        .findFirst()
        .map(d ->
            "- at %s: %s\n"
                    .formatted(
                        utc(d.decidedAt()),
                        d.judgement().trade()
                            ? "you wanted to " + side(d.judgement().direction()) + " at once"
                            : "no trade at once")
                + read(d))
        .orElse("");
  }

  /** Candles on one line each; a mark shows where the plan was made. */
  private static String lines(List<Candle> list, Instant planned) {
    StringBuilder text = new StringBuilder(1024);
    boolean marked = planned == null;
    for (Candle c : list) {
      if (!marked && !c.openTime().isBefore(planned)) {
        text.append("- (you planned the trade here)\n");
        marked = true;
      }
      text.append("- ").append(utc(c.openTime())).append(' ');
      text.append(plain(c.open())).append('/').append(plain(c.high())).append('/');
      text.append(plain(c.low())).append('/').append(plain(c.close()));
      text.append(' ').append(plain(c.volume())).append('\n');
    }
    return text.toString();
  }

  /** Big news around now. */
  private String events(Instant now) {
    StringBuilder text = new StringBuilder(256);
    calendar
        .highImpactBetween(now.minus(EVENTS_BACK), now.plus(EVENTS_AHEAD))
        .forEach(e -> line(text, utc(e.eventTime()), clean(e.title())));
    return text.toString();
  }

  /** Headlines published since the plan, cleaned because they are untrusted text. */
  private static String headlines(MarketNews news, Instant since) {
    if (news == null) {
      return "";
    }
    StringBuilder text = new StringBuilder(512);
    news.headlines().stream()
        .filter(h -> h.publishedAt().isAfter(since))
        .limit(MAX_HEADLINES)
        .forEach(h -> line(text, utc(h.publishedAt()), clean(h.title())));
    return text.toString();
  }

  /** Adds one titled part; a failure is logged and shown as missing, never thrown. */
  private static void part(StringBuilder text, String title, Supplier<String> body) {
    text.append('\n').append(title).append(":\n");
    try {
      String lines = body.get();
      text.append(lines == null || lines.isBlank() ? "- none\n" : lines.strip() + "\n");
    } catch (RuntimeException e) {
      log.warn("Second look: \"{}\" unavailable: {}", title, e.getMessage());
      text.append("- could not be read just now\n");
    }
  }

  /** Adds a labelled line when there is something to say. */
  private static void line(StringBuilder text, String label, String value) {
    if (value != null && !value.isBlank()) {
      text.append("- ").append(label).append(": ").append(value.strip()).append('\n');
    }
  }

  /** The side in words. */
  private static String side(Direction direction) {
    return direction == Direction.LONG ? "buy" : "sell";
  }

  /** Outside text on one line, without characters that could look like structure. */
  private static String clean(String text) {
    return text.replaceAll("[\\r\\n\\t]+", " ").replaceAll("[<>`]", "").strip();
  }

  /** {@code null} as an empty string. */
  private static String blankIfNull(String text) {
    return text == null ? "" : text;
  }

  /** A moment in UTC. */
  private static String utc(Instant at) {
    return HHMM.format(at);
  }

  /** A price without trailing zeros. */
  private static String plain(BigDecimal price) {
    return price.stripTrailingZeros().toPlainString();
  }
}
