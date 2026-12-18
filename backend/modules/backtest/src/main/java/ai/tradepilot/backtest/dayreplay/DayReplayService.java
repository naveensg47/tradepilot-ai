package ai.tradepilot.backtest.dayreplay;

import ai.tradepilot.backtest.mapreplay.MapReplayService;
import ai.tradepilot.backtest.mapreplay.ReplayResult;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.CandleRepository;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Builds the replay of one past day (ADR-0066): the day's real-market 1-minute candles, the AI's
 * plans with "what if it had run" from the trade-map replay (ADR-0063), the account's trades and
 * every moment in time order. The frontend plays it back; nothing here trades or calls the AI.
 */
@Service
public class DayReplayService {

  private static final Logger log = LoggerFactory.getLogger(DayReplayService.class);

  private final DayReplaySource source;
  private final MapReplayService mapReplay;
  private final CandleRepository stored;
  private final DayReplaySettings settings;
  private final Clock clock;

  /**
   * @param source the day's plans, trades and target hits
   * @param mapReplay real-market 1-minute candles and the to-expiry replay of a plan
   * @param stored the app's own candles, used when the 1-minute history cannot be loaded
   * @param settings time zone and range
   * @param clock time source
   */
  public DayReplayService(
      DayReplaySource source,
      MapReplayService mapReplay,
      CandleRepository stored,
      DayReplaySettings settings,
      Clock clock) {
    this.source = source;
    this.mapReplay = mapReplay;
    this.stored = stored;
    this.settings = settings;
    this.clock = clock;
  }

  /**
   * Builds one day.
   *
   * @param userId the account whose trades are shown
   * @param symbol instrument
   * @param date the day, in the trader's time zone
   * @return the day
   * @throws IllegalArgumentException for a day in the future or older than {@code maxDaysBack}
   */
  public DayReplay day(UUID userId, String symbol, LocalDate date) {
    Instant now = clock.instant();
    LocalDate today = LocalDate.ofInstant(now, settings.zone());
    if (date.isAfter(today)) {
      throw new IllegalArgumentException("That day has not happened yet.");
    }
    if (date.isBefore(today.minusDays(settings.maxDaysBack()))) {
      throw new IllegalArgumentException(
          "Days up to %d days back can be replayed.".formatted(settings.maxDaysBack()));
    }
    Instant from = date.atStartOfDay(settings.zone()).toInstant();
    Instant end = date.plusDays(1).atStartOfDay(settings.zone()).toInstant();
    Instant to = end.isAfter(now) ? now : end;

    List<DayPlan> plans = source.plans(userId, symbol, from, to);
    List<DayTrade> trades = source.trades(userId, symbol, from, to);
    List<DayEvent> events =
        DayEvents.build(plans, trades, source.targetHits(userId, symbol, from, to), from, to);

    // The plans' "what if" needs candles past midnight, up to their expiry and the longest hold.
    Instant seriesEnd = latest(plans, to).isAfter(now) ? now : latest(plans, to);
    List<Candle> series = oneMinute(symbol, from.minus(Duration.ofHours(1)), seriesEnd);
    String note = null;
    String size = "1m";
    List<Candle> shown = within(series, from, to);
    if (shown.isEmpty()) {
      shown = stored.findRange(symbol, Timeframe.M5, from, to);
      size = "5m";
      note =
          "Real-market 1-minute history was not available, so the app's 5-minute candles are shown.";
    }
    List<DayReplay.PlanView> views = new ArrayList<>();
    for (DayPlan p : plans) {
      DayReplay.PlanView view = whatIf(p, series);
      views.add(
          new DayReplay.PlanView(
              p, view.whatIf(), view.whatIfR(), ShadowRetest.inspect(p, series, now)));
    }
    log.info(
        "Day replay {} {}: {} {} candle(s), {} plan(s), {} trade(s), {} moment(s)",
        symbol,
        date,
        shown.size(),
        size,
        plans.size(),
        trades.size(),
        events.size());
    return new DayReplay(
        symbol,
        date,
        settings.zone().getId(),
        from,
        to,
        size,
        shown.stream().map(DayReplayService::bar).toList(),
        views,
        trades,
        events,
        note);
  }

  /** The 1-minute history, or nothing when it cannot be loaded (the exchange may be down). */
  private List<Candle> oneMinute(String symbol, Instant from, Instant to) {
    try {
      return mapReplay.oneMinuteCandles(symbol, from, to);
    } catch (RuntimeException e) {
      log.warn("Day replay {}: 1-minute history unavailable ({})", symbol, e.getMessage());
      return List.of();
    }
  }

  /** The plan with its to-expiry replay; without one when there are no candles. */
  private DayReplay.PlanView whatIf(DayPlan p, List<Candle> series) {
    if (series.isEmpty() || p.reEntry()) {
      return new DayReplay.PlanView(p, null, null);
    }
    try {
      ReplayResult r = mapReplay.toExpiry(p.idea(), series);
      return new DayReplay.PlanView(p, r.outcome().name(), r.planR());
    } catch (RuntimeException e) {
      log.warn("Day replay: plan #{} could not be replayed ({})", p.id(), e.getMessage());
      return new DayReplay.PlanView(p, null, null);
    }
  }

  /** The latest moment any plan could still matter: its expiry plus a day of holding. */
  private static Instant latest(List<DayPlan> plans, Instant to) {
    Instant latest = to;
    for (DayPlan p : plans) {
      Instant until = p.expiresAt().plus(Duration.ofHours(24));
      if (until.isAfter(latest)) {
        latest = until;
      }
    }
    return latest;
  }

  /** Candles that opened inside the window. */
  private static List<Candle> within(List<Candle> series, Instant from, Instant to) {
    return series.stream()
        .filter(c -> !c.openTime().isBefore(from) && c.openTime().isBefore(to))
        .toList();
  }

  /** A candle for the chart. */
  private static DayReplay.Bar bar(Candle c) {
    return new DayReplay.Bar(
        c.openTime().getEpochSecond(),
        c.open().doubleValue(),
        c.high().doubleValue(),
        c.low().doubleValue(),
        c.close().doubleValue());
  }
}
