package ai.tradepilot.signal.ailed;

import ai.tradepilot.analysis.judge.ReadyTrade;
import ai.tradepilot.analysis.judge.claude.AiBudgetStatus;
import ai.tradepilot.analysis.judge.claude.DailyAiBudget;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.signal.afternews.AfterNews;
import ai.tradepilot.signal.ailed.ReadPace.Pace;
import ai.tradepilot.signal.decision.StopFloor;
import ai.tradepilot.signal.openingbell.OpeningBell;
import ai.tradepilot.signal.style.StyleProfile;
import ai.tradepilot.signal.style.TradeTypes;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BiPredicate;
import java.util.function.Function;
import java.util.function.Supplier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;

/**
 * Decides when the AI reads an instrument itself and writes the trader's limits for its plan
 * (ADR-0037). Code no longer has to find a setup first: at a steady pace the AI looks at the
 * levels, candles and news and may plan a trade, which code then checks.
 *
 * <p>The pace is aligned to the clock ({@link AiLedSettings#every()}), so a 5 minute style still
 * asks every 15 minutes by default; it slows down when money runs short ({@link ReadPace}) and
 * stops at {@link AiLedSettings#budgetShare()} of the day's AI budget, leaving the rest for code
 * candidates.
 */
@Component
public class AiLedRead {

  private static final Logger log = LoggerFactory.getLogger(AiLedRead.class);
  private static final DateTimeFormatter HHMM =
      DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT).withZone(ZoneOffset.UTC);

  private final AiLedSettings settings;
  private final ReadPace schedule;
  private final AtomicReference<Pace> lastPace = new AtomicReference<>(Pace.FULL);
  private final Supplier<AiBudgetStatus> budget;
  private final Function<String, String> recentCalls;
  private final MultiFrameView frames;
  private final ReadyTradeBook book;
  private final OpeningBell openingBell;
  private StopFloor stopFloor = StopFloor.NONE;
  private StrategiesLead lead;
  private final AfterNews afterNews;

  /**
   * The constructor Spring uses.
   *
   * @param settings pace, instruments and limits
   * @param budget the daily AI budget
   * @param recentCalls the AI's own track record (daily learning)
   * @param frames the bigger charts around the entry chart (ADR-0039)
   * @param book the ready trades code watches (ADR-0039)
   * @param openingBell breakouts and fake-outs right after the market opens (ADR-0074)
   * @param afterNews follow-throughs and reversals right after big news (ADR-0078)
   */
  @Autowired
  public AiLedRead(
      AiLedSettings settings,
      DailyAiBudget budget,
      RecentCalls recentCalls,
      MultiFrameView frames,
      ReadyTradeBook book,
      OpeningBell openingBell,
      AfterNews afterNews) {
    this(settings, budget::status, recentCalls::of, frames, book, openingBell, afterNews);
  }

  /**
   * With any budget source and no track record, for tests.
   *
   * @param settings pace, instruments and limits
   * @param budget current spend and limit
   */
  public AiLedRead(AiLedSettings settings, Supplier<AiBudgetStatus> budget) {
    this(settings, budget, symbol -> "");
  }

  /**
   * With any budget source and track record, for tests.
   *
   * @param settings pace, instruments and limits
   * @param budget current spend and limit
   * @param recentCalls the track record of an instrument as plain lines ("" for none)
   */
  public AiLedRead(
      AiLedSettings settings,
      Supplier<AiBudgetStatus> budget,
      Function<String, String> recentCalls) {
    this(settings, budget, recentCalls, null, null);
  }

  /**
   * With every collaborator, for tests.
   *
   * @param settings pace, instruments and limits
   * @param budget current spend and limit
   * @param recentCalls the track record of an instrument as plain lines ("" for none)
   * @param frames the bigger charts, or {@code null} for none
   * @param book the ready trades, or {@code null} for none
   */
  public AiLedRead(
      AiLedSettings settings,
      Supplier<AiBudgetStatus> budget,
      Function<String, String> recentCalls,
      MultiFrameView frames,
      ReadyTradeBook book) {
    this(settings, budget, recentCalls, frames, book, null);
  }

  /**
   * With every collaborator and the opening bell, for tests.
   *
   * @param settings pace, instruments and limits
   * @param budget current spend and limit
   * @param recentCalls the track record of an instrument as plain lines ("" for none)
   * @param frames the bigger charts, or {@code null} for none
   * @param book the ready trades, or {@code null} for none
   * @param openingBell the opening-bell setup, or {@code null} for none (ADR-0074)
   */
  public AiLedRead(
      AiLedSettings settings,
      Supplier<AiBudgetStatus> budget,
      Function<String, String> recentCalls,
      MultiFrameView frames,
      ReadyTradeBook book,
      OpeningBell openingBell) {
    this(settings, budget, recentCalls, frames, book, openingBell, null);
  }

  /**
   * With every collaborator, the opening bell and the after-the-news setup, for tests.
   *
   * @param settings pace, instruments and limits
   * @param budget current spend and limit
   * @param recentCalls the track record of an instrument as plain lines ("" for none)
   * @param frames the bigger charts, or {@code null} for none
   * @param book the ready trades, or {@code null} for none
   * @param openingBell the opening-bell setup, or {@code null} for none (ADR-0074)
   * @param afterNews the after-the-news setup, or {@code null} for none (ADR-0078)
   */
  public AiLedRead(
      AiLedSettings settings,
      Supplier<AiBudgetStatus> budget,
      Function<String, String> recentCalls,
      MultiFrameView frames,
      ReadyTradeBook book,
      OpeningBell openingBell,
      AfterNews afterNews) {
    this.settings = settings;
    this.schedule = new ReadPace(settings);
    this.budget = budget;
    this.recentCalls = recentCalls;
    this.frames = frames;
    this.book = book;
    this.openingBell = openingBell;
    this.afterNews = afterNews;
  }

  /**
   * The bigger charts around the entry chart as plain lines (ADR-0039).
   *
   * @param symbol instrument
   * @param closeTime close time of the entry candle
   * @return the lines, or an empty string
   */
  public String biggerCharts(String symbol, Instant closeTime) {
    return frames == null ? "" : frames.describe(symbol, closeTime);
  }

  /**
   * Arms a read's ready trades, replacing the instrument's earlier ones (ADR-0039).
   *
   * @param symbol instrument
   * @param decisionId the read
   * @param ideas the AI's ready trades (possibly empty)
   * @param atr average candle range at the read
   * @param price the price at the read
   * @param takenNow the side of a trade the read takes at once, or {@code null}; the map then holds
   *     that side only (ADR-0116)
   */
  public void arm(
      String symbol,
      long decisionId,
      List<ReadyTrade> ideas,
      List<Long> cancels,
      double atr,
      double price,
      Direction takenNow) {
    if (book != null) {
      book.arm(symbol, decisionId, ideas, cancels, atr, price, takenNow);
    }
  }

  /**
   * The instrument's trade map as the AI sees it in the brief (ADR-0061): each waiting ready trade
   * with its number, so the next read neither repeats nor forgets it.
   *
   * @param symbol instrument
   * @return lines for the brief, or an empty string when nothing waits
   */
  public String tradeMap(String symbol) {
    if (book == null) {
      return "";
    }
    List<ArmedTrade> waiting = book.waiting(symbol);
    if (waiting.isEmpty()) {
      return "";
    }
    StringBuilder text = new StringBuilder("Your trade map (still waiting; cancel by number):\n");
    for (ArmedTrade t : waiting) {
      ReadyTrade i = t.idea();
      text.append(
          f(
              "- #%d %s%s %s, trigger %s, stop %s, TP1 %s, valid until %s UTC: %s%n",
              t.id(),
              i.style() == null ? "" : i.style().name() + " ",
              i.direction(),
              i.setupType(),
              points(i.trigger()),
              points(i.stop()),
              points(i.target1()),
              HHMM.format(t.expiresAt()),
              i.reason()));
    }
    return text.toString();
  }

  /**
   * The settings.
   *
   * @return pace, instruments and limits
   */
  public AiLedSettings settings() {
    return settings;
  }

  /**
   * Why the AI does not read this candle itself, or empty when it should (ADR-0039): every {@link
   * AiLedSettings#fastEvery()} in the fast windows (market opens), every {@link
   * AiLedSettings#every()} otherwise, and at once after a candle at least {@link
   * AiLedSettings#bigCandleAtr()} average ranges tall, an opening-bell breakout or fake-out
   * (ADR-0074) or an after-the-news follow-through or reversal (ADR-0078); always within the budget
   * share. When the money left cannot keep that pace up until the budget day ends, the reads come
   * further apart instead of stopping (ADR-0128, {@link ReadPace}). Where adopted strategies lead,
   * the reads are rarer and a tall candle alone does not start one (ADR-0144).
   *
   * @param symbol instrument symbol
   * @param closeTime close time of the candle that just closed
   * @param candleRange high minus low of that candle
   * @param atr average candle range at the close
   * @return the reason not to ask, or empty to ask
   */
  public Optional<String> notNow(String symbol, Instant closeTime, double candleRange, double atr) {
    if (!settings.covers(symbol)) {
      return Optional.of("the AI's own read is off for " + symbol);
    }
    boolean bell =
        (openingBell != null && openingBell.at(symbol, closeTime).isPresent())
            || (afterNews != null && afterNews.at(symbol, closeTime).isPresent());
    List<String> scheduled = settings.symbols().isEmpty() ? List.of(symbol) : settings.symbols();
    Set<String> led = led(scheduled);
    ReadPace schedule = pace(led);
    boolean bigCandle =
        bell || (!led.contains(symbol) && atr > 0 && candleRange >= settings.bigCandleAtr() * atr);
    AiBudgetStatus status = budget.get();
    Pace pace = Pace.FULL;
    if (status != null
        && status.limitDollars() != null
        && status.limitDollars().signum() > 0
        && status.spentDollars() != null) {
      BigDecimal left =
          status.limitDollars().multiply(settings.budgetShare()).subtract(status.spentDollars());
      if (left.signum() <= 0) {
        log.info(
            "AI's own read paused for {}: ${} of ${} spent today (share {})",
            symbol,
            status.spentDollars().toPlainString(),
            status.limitDollars().toPlainString(),
            settings.budgetShare().toPlainString());
        return Optional.of(
            "the AI's own reads used their share of today's AI budget; code setups are still"
                + " judged");
      }
      pace = schedule.affordable(scheduled, closeTime, left, status.readCost());
      logChange(pace, status);
      if (bigCandle
          && !schedule.due(symbol, closeTime, pace)
          && schedule
                  .costOfRest(scheduled, closeTime, Pace.SLOWEST, status.readCost())
                  .add(status.readCost())
                  .compareTo(left)
              > 0) {
        return Optional.of("the rest of today's AI budget is kept for the regular reads");
      }
    }
    if (!bigCandle && !schedule.due(symbol, closeTime, pace)) {
      return Optional.of(
          "the AI reads the market itself every %d minutes%s%s%s"
              .formatted(
                  schedule.step(symbol, closeTime, pace).toMinutes(),
                  inFastWindow(closeTime) ? " in the market opens" : "",
                  led.contains(symbol) ? ", because your strategies lead here" : "",
                  pace == Pace.FULL ? "" : " for now, so today's AI budget lasts"));
    }
    if (bigCandle && !bell) {
      log.info(
          "{} candle range {} is {} average ranges: the AI reads the market now",
          symbol,
          points(candleRange),
          points(candleRange / atr));
    }
    return Optional.empty();
  }

  /** The markets where adopted strategies lead, or none. */
  private Set<String> led(List<String> symbols) {
    return lead == null ? Set.of() : lead.among(symbols);
  }

  /** The schedule with the markets strategies lead read less often (ADR-0144). */
  private ReadPace pace(Set<String> led) {
    return led.isEmpty() ? schedule : new ReadPace(settings, led, lead.slower());
  }

  /** Logs once each time the reads slow down or speed up again. */
  private void logChange(Pace pace, AiBudgetStatus status) {
    if (lastPace.getAndSet(pace) != pace) {
      log.info(
          "AI's own reads now at pace {}: ${} of ${} spent today, about ${} a read",
          pace,
          status.spentDollars().toPlainString(),
          status.limitDollars().toPlainString(),
          status.readCost().toPlainString());
    }
  }

  /**
   * Why the AI does not read this candle itself, ignoring candle size (pace and budget only).
   *
   * @param symbol instrument symbol
   * @param closeTime close time of the candle that just closed
   * @return the reason not to ask, or empty to ask
   */
  public Optional<String> notNow(String symbol, Instant closeTime) {
    return notNow(symbol, closeTime, 0, 0);
  }

  /**
   * What the scheduled reads still ahead today cost at full pace, so other uses of the AI leave
   * that money alone (ADR-0137).
   *
   * @param now the current moment
   * @param open whether an instrument's market is open at a moment
   * @return dollars until the budget day ends; zero when the AI's own reads are off
   */
  public BigDecimal costOfRestToday(Instant now, BiPredicate<String, Instant> open) {
    AiBudgetStatus status = budget.get();
    if (!settings.enabled() || status == null || status.readCost() == null) {
      return BigDecimal.ZERO;
    }
    // Reads happen at candle closes, so count from the next one.
    long candle = settings.base().duration().toSeconds();
    Instant next = Instant.ofEpochSecond(Math.ceilDiv(now.getEpochSecond(), candle) * candle);
    // The next close can already be tomorrow's first; then nothing is left of today.
    long day = 86_400;
    return Math.floorDiv(next.getEpochSecond(), day) == Math.floorDiv(now.getEpochSecond(), day)
        ? pace(led(settings.symbols()))
            .costOfRest(settings.symbols(), next, Pace.FULL, status.readCost(), open)
        : BigDecimal.ZERO;
  }

  /**
   * {@code true} during a fast window (the London or New York open), in each city's own time.
   *
   * @param at the moment
   * @return whether a window is open
   */
  public boolean inFastWindow(Instant at) {
    return schedule.inFastWindow(at);
  }

  /**
   * The trader's limits for the AI's own plan, as plain lines for the prompt: the stop range from
   * the style (in points, from the candle range now), the smallest first target and the costs; then
   * the AI's own recent calls on the instrument and how they went, so it learns from them daily.
   *
   * @param symbol instrument symbol
   * @param atr average candle range at the close
   * @param profile the instrument's trading style
   * @return the brief
   */
  public String brief(String symbol, double atr, StyleProfile profile) {
    return brief(symbol, atr, profile, null);
  }

  /**
   * The brief, with the opening-bell block first when this close made an opening-bell setup
   * (ADR-0074), and the after-the-news block when it made an after-the-news setup (ADR-0078).
   *
   * @param symbol instrument symbol
   * @param atr average candle range at the close
   * @param profile the instrument's trading style
   * @param closeTime close time of the candle read, or {@code null}
   * @return the brief
   */
  public String brief(String symbol, double atr, StyleProfile profile, Instant closeTime) {
    StringBuilder text = new StringBuilder(256);
    openers(text, symbol, closeTime);
    text.append(
        f(
            "- stop between %s and %s points from the entry (the market's normal candle range now"
                + " is about %s points)%n",
            points(profile.minStopAtr().doubleValue() * atr),
            points(profile.maxStopAtr().doubleValue() * atr),
            points(atr)));
    firstTarget(text, symbol, profile);
    text.append(
        f(
            "- the final target must pay at least %sx the risk%n",
            profile.minRewardToRisk().stripTrailingZeros().toPlainString()));
    return rest(text, symbol);
  }

  /**
   * The brief with a stop range per trade type (ADR-0114): the AI picks scalp, intraday or swing
   * for each trade, and each type's stop range comes from its own chart's normal candle range, so a
   * swing stop beyond an hourly level is inside the limits instead of rejected as too wide.
   *
   * @param symbol instrument symbol
   * @param offered the trade types allowed now, with their limits
   * @param closeTime close time of the candle read, or {@code null}
   * @return the brief
   */
  public String brief(String symbol, List<TradeTypes.Limits> offered, Instant closeTime) {
    return brief(symbol, offered, closeTime, null);
  }

  /**
   * The brief with a stop range per trade type, where no stop is closer than a normal pullback and
   * the trading costs allow (ADR-0118). A type whose usual widest stop is inside that floor gets
   * the floor as its stop.
   *
   * @param symbol instrument symbol
   * @param offered the trade types allowed now, with their limits
   * @param closeTime close time of the candle read, or {@code null}
   * @param entry the entry price, or {@code null} for no stop floor
   * @return the brief
   */
  public String brief(
      String symbol, List<TradeTypes.Limits> offered, Instant closeTime, BigDecimal entry) {
    double room = entry == null ? 0 : stopFloor.minStopPoints(symbol, entry).doubleValue();
    StringBuilder text = new StringBuilder(512);
    openers(text, symbol, closeTime);
    text.append(
        "- trade types you may plan (set tradeType on every trade); each stop range comes from"
            + " that chart's normal candle range now:\n");
    for (TradeTypes.Limits l : offered) {
      StyleProfile p = l.profile();
      double widest = p.maxStopAtr().doubleValue() * l.atr();
      if (room >= widest) {
        text.append(
            f(
                "  - %s on %s candles: stop %s points from the entry (a normal pullback now needs"
                    + " that much), final target at least %sx the risk; a bigger trade type may fit"
                    + " better%n",
                l.style().name(),
                l.timeframe().code(),
                points(room),
                p.minRewardToRisk().stripTrailingZeros().toPlainString()));
        continue;
      }
      text.append(
          f(
              "  - %s on %s candles (normal range about %s points): stop between %s and %s points"
                  + " from the entry, final target at least %sx the risk%n",
              l.style().name(),
              l.timeframe().code(),
              points(l.atr()),
              points(Math.max(room, p.minStopAtr().doubleValue() * l.atr())),
              points(widest),
              p.minRewardToRisk().stripTrailingZeros().toPlainString()));
    }
    if (offered.stream().noneMatch(l -> l.style() == TradingStyle.SCALP)) {
      // ADR-0193: the same tight trade under another name would cost just as much.
      text.append(
          "  - no SCALP on this market: costs take too much of a scalp's stop. Plan INTRADAY or"
              + " SWING with room for that chart, or no trade; not a scalp under another name\n");
    }
    firstTarget(text, symbol, offered.getFirst().profile());
    return rest(text, symbol);
  }

  /**
   * Tells the AI the closest stop allowed (ADR-0118), the same floor the plan check uses.
   *
   * @param floor the closest stop allowed per instrument
   */
  @Autowired(required = false)
  public void useStopFloor(StopFloor floor) {
    this.stopFloor = floor == null ? StopFloor.NONE : floor;
  }

  /**
   * Lets the AI look for its own trades less often where adopted strategies lead (ADR-0144).
   *
   * @param strategies tells which markets those are
   */
  @Autowired(required = false)
  public void useStrategiesLead(StrategiesLead strategies) {
    this.lead = strategies;
  }

  /** The opening-bell and after-the-news blocks, when this close made one. */
  private void openers(StringBuilder text, String symbol, Instant closeTime) {
    if (openingBell != null && closeTime != null) {
      text.append(openingBell.describe(symbol, closeTime));
    }
    if (afterNews != null && closeTime != null) {
      text.append(afterNews.describe(symbol, closeTime));
    }
  }

  /** The smallest TP1 line: the configured minimum, raised to clear the costs (ADR-0044). */
  private void firstTarget(StringBuilder text, String symbol, StyleProfile profile) {
    BigDecimal first = minFirstTarget(symbol, profile);
    BigDecimal floor = settings.firstTargetFloorOf(symbol);
    if (floor != null && (first == null || floor.compareTo(first) > 0)) {
      first = floor; // TP1 must clear the costs (ADR-0044)
    }
    if (first != null) {
      text.append(
          f(
              "- TP1 at least %s points from the entry%n",
              first.stripTrailingZeros().toPlainString()));
    }
  }

  /** Costs, entry, the trade map and the AI's own recent calls: the end of every brief. */
  private String rest(StringBuilder text, String symbol) {
    BigDecimal cost = settings.costOf(symbol);
    if (cost != null) {
      text.append(
          f(
              "- trading costs are about %s points per round trip; targets smaller than that are"
                  + " not worth it%n",
              cost.toPlainString()));
    }
    text.append("- the entry is the close of this candle, at market\n");
    text.append(tradeMap(symbol));
    String record = recentCalls.apply(symbol);
    if (record != null && !record.isBlank()) {
      text.append(
          "Your own recent calls on this instrument (learn from them: lean on what worked, be"
              + " pickier where you lost, but do not stop trading after a few losses):\n");
      text.append(record.strip()).append('\n');
    }
    return text.toString();
  }

  /**
   * Smallest first target for an instrument: the configured one, else the style's point target.
   *
   * @param symbol instrument symbol
   * @param profile the instrument's trading style
   * @return points, or {@code null} when neither is set
   */
  public BigDecimal minFirstTarget(String symbol, StyleProfile profile) {
    BigDecimal configured = settings.minFirstTargetOf(symbol);
    return configured != null ? configured : profile.targetPointsOf(symbol);
  }

  /** A distance as plain text with at most two decimals. */
  private static String points(double value) {
    return BigDecimal.valueOf(value)
        .setScale(2, RoundingMode.HALF_UP)
        .stripTrailingZeros()
        .toPlainString();
  }

  /** Formats with a fixed locale so decimals always use a dot. */
  private static String f(String pattern, Object... args) {
    return String.format(Locale.ROOT, pattern, args);
  }
}
