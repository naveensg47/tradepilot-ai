package ai.tradepilot.indexes;

import ai.tradepilot.indexes.PaperTrade.ExitReason;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Finds and follows scalp, intraday and swing trades in weekly Nifty and Sensex options, on paper
 * (ADR-0198). It opens a trade only while its signal is fresh, never afterwards, so the record
 * holds only trades that could have been taken. Trades that ended while the app was off are ended
 * from the stored minute candles. No order is placed and the AI is not asked.
 */
@Service
public class PaperTrader {

  private static final Logger log = LoggerFactory.getLogger(PaperTrader.class);

  private static final Duration MINUTE = Duration.ofMinutes(1);
  private static final Duration SIGNAL_LENGTH = Duration.ofMinutes(5);

  /** Older prices are too late to open a trade on. */
  private static final Duration FRESH = Duration.ofMinutes(3);

  /** A signal is used this long after its candle closed. */
  private static final Duration SIGNAL_LIFE = Duration.ofMinutes(4);

  /** After a night, the first prices of the day may come late. */
  private static final Duration MORNING_LIFE = Duration.ofMinutes(15);

  /** Wait after the close until the last candle of the day is complete. */
  private static final Duration SETTLING = Duration.ofMinutes(5);

  private static final Duration SCALP_LIFE = Duration.ofMinutes(60);
  private static final Duration INTRADAY_GAP = Duration.ofMinutes(45);
  private static final LocalTime DAY_TRADES_END = LocalTime.of(15, 10);
  private static final LocalTime SETTLEMENT_START = LocalTime.of(15, 0);

  // When the signal candle must close, as in the test on past prices.
  private static final LocalTime SCALP_FROM = LocalTime.of(9, 35);
  private static final LocalTime SCALP_TO = LocalTime.of(15, 0);
  private static final LocalTime INTRADAY_FROM = LocalTime.of(10, 15);
  private static final LocalTime INTRADAY_TO = LocalTime.of(14, 0);

  /** A plan that is not from the rules may start a day trade up to now (ADR-0200). */
  private static final LocalTime INTRADAY_LAST = LocalTime.of(14, 30);

  /** Smallest stop of such a plan, in usual 5 minute candles. */
  private static final double SMALLEST_STOP = 0.8;

  private static final LocalTime SWING_FROM = LocalTime.of(15, 0);
  private static final LocalTime SWING_TO = LocalTime.of(15, 20);

  /** Distance of a scalp's stop and target, in usual 5 minute candles. */
  private static final double SCALP_STOP = 2;

  private static final double SCALP_TARGET = 4;

  /** Days over which the usual day's move is averaged for the swing stop. */
  private static final int RANGE_DAYS = 14;

  /** Options worth less than this are not traded: charges would eat everything. */
  static final double SMALLEST_RISK = 3;

  private final IndexCandles candles;
  private final IndexSettings indexes;
  private final IndexOptionSettings settings;
  private final PaperTradeRepository repository;
  private final Clock clock;
  private final TradingDays tradingDays;
  private final OptionDesk desk;
  private final AdoptedIndexStrategies adopted;

  /**
   * A trader with the built-in rules only, for replaying a past day (ADR-0200).
   *
   * @param candles candle feed
   * @param indexes the followed indexes
   * @param settings their weekly options
   * @param repository stored trades
   * @param clock time source
   */
  public PaperTrader(
      IndexCandles candles,
      IndexSettings indexes,
      IndexOptionSettings settings,
      PaperTradeRepository repository,
      Clock clock) {
    this(candles, indexes, settings, repository, clock, AdoptedIndexStrategies.NONE);
  }

  /**
   * @param candles candle feed
   * @param indexes the followed indexes
   * @param settings their weekly options
   * @param repository stored trades
   * @param clock time source
   * @param adopted strategies the trader picked instead of the built-in rules (ADR-0201)
   */
  @Autowired
  public PaperTrader(
      IndexCandles candles,
      IndexSettings indexes,
      IndexOptionSettings settings,
      PaperTradeRepository repository,
      Clock clock,
      AdoptedIndexStrategies adopted) {
    this.candles = candles;
    this.indexes = indexes;
    this.settings = settings;
    this.repository = repository;
    this.clock = clock;
    this.adopted = adopted;
    this.tradingDays = new TradingDays(indexes.holidays());
    this.desk = new OptionDesk(settings, tradingDays);
  }

  /** Prices of one index and India VIX at one look. */
  private record Look(Instant now, List<Candle> minutes, TreeMap<Instant, Candle> vix) {

    /** India VIX at a moment; the oldest known one when the moment is older. */
    double vixAt(Instant at) {
      var entry = vix.floorEntry(at);
      return (entry == null ? vix.firstEntry() : entry).getValue().close();
    }
  }

  /**
   * Follows open trades and looks for new ones, twice a minute. On a cron, not a fixed delay, so a
   * slow feed never holds up the Bitcoin and gold jobs (as in {@link IndexAdvisor}).
   */
  @Scheduled(cron = "${tradepilot.index-options.refresh-cron:10,40 * * * * *}")
  public void refresh() {
    if (settings.enabled()) {
      check();
    }
  }

  /** One look at every index: follows its open trades, then opens what the rules call for. */
  void check() {
    Instant now = clock.instant();
    List<PaperTrade> open = repository.open();
    for (IndexSettings.Market market : indexes.markets()) {
      List<PaperTrade> mine = open.stream().filter(t -> t.market().equals(market.key())).toList();
      boolean trading = tradingDays.isOpen(now);
      if (!trading && mine.stream().noneMatch(t -> !now.isBefore(t.closeBy().plus(SETTLING)))) {
        continue;
      }
      try {
        Look look = look(market, now);
        List<PaperTrade> running = new ArrayList<>();
        for (PaperTrade trade : mine) {
          PaperTrade after = follow(market, trade, look);
          if (after.open()) {
            running.add(after);
          }
        }
        if (trading) {
          findNew(market, running, look);
        }
      } catch (RuntimeException e) {
        log.warn("{} paper trades not checked: {}", market.name(), e.getMessage());
      }
    }
  }

  /**
   * Brings every open trade up to the clock's time without looking for new ones (ADR-0200).
   *
   * @param market the index
   */
  void followOnly(IndexSettings.Market market) {
    Look look = look(market, clock.instant());
    repository.open().stream()
        .filter(t -> t.market().equals(market.key()))
        .forEach(t -> follow(market, t, look));
  }

  /**
   * Opens a trade that someone else than the rules asked for, at the newest price, with the same
   * options, costs and time limits (ADR-0200).
   *
   * @param market the index
   * @param plan the trade
   * @return why it was not opened, in plain words, or empty when it was
   */
  Optional<String> openPlan(IndexSettings.Market market, DayPlan plan) {
    Look look = look(market, clock.instant());
    LocalDate today = look.now().atZone(TradingDays.INDIA).toLocalDate();
    LocalTime time = look.now().atZone(TradingDays.INDIA).toLocalTime();
    List<PaperTrade> running =
        repository.open().stream().filter(t -> t.market().equals(market.key())).toList();
    if (!ofType(running, plan.type()).isEmpty()) {
      return Optional.of("A trade of this kind was still running.");
    }
    if (plan.type() == PaperType.INTRADAY ? time.isAfter(INTRADAY_LAST) : time.isAfter(SCALP_TO)) {
      return Optional.of("Too late in the day for a new trade.");
    }
    double spot = look.minutes().getLast().close();
    double stop = plan.side() == Side.BUY ? spot - plan.stop() : plan.stop() - spot;
    double target = plan.side() == Side.BUY ? plan.target() - spot : spot - plan.target();
    if (stop <= 0 || target <= 0) {
      return Optional.of("The price had already passed its stop or its target.");
    }
    if (stop < usualFive(look, today) * SMALLEST_STOP) {
      return Optional.of("Its stop was inside the normal 5 minute swings.");
    }
    Instant end = today.atTime(DAY_TRADES_END).atZone(TradingDays.INDIA).toInstant();
    Instant closeBy =
        switch (plan.type()) {
          case SCALP -> {
            Instant hour = look.now().plus(SCALP_LIFE);
            yield hour.isBefore(end) ? hour : end;
          }
          case INTRADAY -> end;
          case SWING ->
              tradingDays
                  .expiry(today, settings.contract(market.key()).expiryDay(), 1)
                  .atTime(TradingDays.CLOSE)
                  .atZone(TradingDays.INDIA)
                  .toInstant();
        };
    return open(
            market, plan.type(), plan.side(), plan.reason(), plan.at(), closeBy, stop, target, look)
        ? Optional.empty()
        : Optional.of("The option was worth too little to trade.");
  }

  /**
   * Closes the trade of a plan at the newest price, because its owner wants out (ADR-0203). Nothing
   * happens when it has already ended.
   *
   * @param market the index
   * @param plan the plan it was opened for
   */
  void closePlan(IndexSettings.Market market, DayPlan plan) {
    Look look = look(market, clock.instant());
    repository.open().stream()
        .filter(t -> t.market().equals(market.key()))
        .filter(t -> t.type() == plan.type() && t.signalAt().equals(plan.at()))
        .forEach(t ->
            repository.update(
                end(t, look, look.now(), look.minutes().getLast().close(), ExitReason.HAND)));
  }

  /** Usual size of a 5 minute candle lately, in points. */
  private double usualFive(Look look, LocalDate today) {
    List<Candle> fives =
        closedFives(look.minutes(), tradingDays.before(today), look.minutes().getLast().start());
    return fives.stream()
        .skip(Math.max(0, fives.size() - DayPush.RANGE_CANDLES))
        .mapToDouble(c -> c.high() - c.low())
        .average()
        .orElse(0);
  }

  /** Reads the prices. */
  private Look look(IndexSettings.Market market, Instant now) {
    TreeMap<Instant, Candle> vix = new TreeMap<>();
    candles.candles(settings.vixSymbol(), CandleInterval.M1).forEach(c -> vix.put(c.start(), c));
    return new Look(now, candles.candles(market.feedSymbol(), CandleInterval.M1), vix);
  }

  /** Brings one trade up to date and stores what changed. */
  private PaperTrade follow(IndexSettings.Market market, PaperTrade trade, Look look) {
    PaperTrade after = advance(market, trade, look);
    if (after != trade) {
      repository.update(after);
      if (!after.open()) {
        log.info(
            "Paper trade #{} {} {} ended by {} at {}: {} rupees after {} charges",
            after.id(),
            after.market(),
            after.type(),
            after.exitReason(),
            after.exitIndex(),
            after.net(),
            after.charges());
      }
    }
    return after;
  }

  /** Walks the trade through every full minute it has not seen. */
  private PaperTrade advance(IndexSettings.Market market, PaperTrade trade, Look look) {
    boolean overdue = !look.now().isBefore(trade.closeBy().plus(SETTLING));
    Candle seen = null;
    for (Candle minute : look.minutes()) {
      Instant end = minute.start().plus(MINUTE);
      boolean unfinished = minute == look.minutes().getLast() && !overdue;
      if (minute.start().isBefore(trade.checkedTo()) || unfinished) {
        continue;
      }
      if (!minute.start().isBefore(trade.closeBy())) {
        break;
      }
      seen = minute;
      Optional<ExitReason> exit = exit(trade, minute.close(), end);
      if (exit.isPresent()) {
        return end(trade, look, end, minute.close(), exit.get());
      }
    }
    if (overdue) {
      // The feed has no candle for the last minute: the last one before it must do, or the day's.
      LocalDate lastDay = trade.closeBy().atZone(TradingDays.INDIA).toLocalDate();
      boolean sameDay = seen != null && IndexMarketData.dayOf(seen).equals(lastDay);
      double price = sameDay ? seen.close() : closeOf(market, lastDay);
      return end(trade, look, trade.closeBy(), price, lastReason(trade));
    }
    Candle newest = look.minutes().getLast();
    if (newest.start().isBefore(trade.openedAt().minus(FRESH))) {
      return trade;
    }
    Instant at = newest.start();
    return trade.valued(
        desk.closing(trade.legs(), newest.close(), look.vixAt(at), at),
        seen == null ? trade.checkedTo() : seen.start().plus(MINUTE));
  }

  /** Whether a minute's last price ends the trade, and why. */
  private static Optional<ExitReason> exit(PaperTrade trade, double price, Instant end) {
    BigDecimal index = BigDecimal.valueOf(price);
    if (trade.stopIndex() != null && trade.side().gain(trade.stopIndex(), index).signum() <= 0) {
      return Optional.of(ExitReason.STOP);
    }
    if (trade.targetIndex() != null
        && trade.side().gain(trade.targetIndex(), index).signum() >= 0) {
      return Optional.of(ExitReason.TARGET);
    }
    return end.isBefore(trade.closeBy()) ? Optional.empty() : Optional.of(lastReason(trade));
  }

  /** How a trade ends when nothing ended it before. */
  private static ExitReason lastReason(PaperTrade trade) {
    return trade.type() == PaperType.SWING ? ExitReason.EXPIRY : ExitReason.TIME;
  }

  /** Books the end of a trade. */
  private PaperTrade end(PaperTrade trade, Look look, Instant at, double price, ExitReason why) {
    if (why != ExitReason.EXPIRY) {
      return trade.ended(desk.closing(trade.legs(), price, look.vixAt(at), at), at, price, why);
    }
    // The exchange settles options on the average price of the last half hour.
    Instant from = trade.closeBy().minus(Duration.between(SETTLEMENT_START, TradingDays.CLOSE));
    double settlement =
        look.minutes().stream()
            .filter(c -> !c.start().isBefore(from) && c.start().isBefore(trade.closeBy()))
            .mapToDouble(Candle::close)
            .average()
            .orElse(price);
    return trade.ended(OptionDesk.expired(trade.legs(), settlement), at, settlement, why);
  }

  /** The day's closing price, for a trade that ended longer ago than minute candles reach. */
  private double closeOf(IndexSettings.Market market, LocalDate day) {
    return candles.candles(market.feedSymbol(), CandleInterval.D1).stream()
        .filter(c -> IndexMarketData.dayOf(c).equals(day))
        .findFirst()
        .orElseThrow(() -> new IllegalStateException("no price of " + day))
        .close();
  }

  /** Opens what the rules call for now. */
  private void findNew(IndexSettings.Market market, List<PaperTrade> running, Look look) {
    Candle newest = look.minutes().getLast();
    Candle vix = look.vix().lastEntry().getValue();
    Instant oldest = look.now().minus(FRESH);
    if (newest.start().isBefore(oldest) || vix.start().isBefore(oldest.minus(FRESH))) {
      log.debug("{} prices are too old to open a trade: {}", market.name(), newest.start());
      return;
    }
    LocalDate today = IndexMarketData.dayOf(newest);
    List<PaperTrade> opened =
        repository
            .between(today.atStartOfDay(TradingDays.INDIA).toInstant(), look.now().plus(MINUTE))
            .stream()
            .filter(t -> t.market().equals(market.key()))
            .toList();
    Map<PaperType, AdoptedIndexStrategies.Adopted> picked = new EnumMap<>(PaperType.class);
    for (PaperType type : PaperType.values()) {
      adopted.inUse(market.key(), type).ifPresent(a -> picked.put(type, a));
    }
    findDayTrades(market, running, opened, look, today, picked.keySet());
    if (!picked.containsKey(PaperType.SWING)) {
      findSwing(market, running, look, today);
    }
    picked.values().forEach(a -> findAdopted(market, a, running, look, today));
  }

  /**
   * Opens what an adopted strategy calls for (ADR-0201): one trade of its type at a time, soon
   * after the candle that called for it closed. A swing found at yesterday's close opens this
   * morning.
   */
  private void findAdopted(
      IndexSettings.Market market,
      AdoptedIndexStrategies.Adopted picked,
      List<PaperTrade> running,
      Look look,
      LocalDate today) {
    IndexStrategy strategy = picked.strategy();
    PaperType type = strategy.type();
    if (!ofType(running, type).isEmpty()) {
      return;
    }
    IndexSeries series = closedCandles(market, strategy.candle(), look, today);
    int last = series.size() - 1;
    if (last < 0 || !strategy.mayStart(series.endTime(last))) {
      return;
    }
    Instant signalAt = series.end(last);
    Instant from =
        series.day(last).equals(today)
            ? signalAt
            : today.atTime(TradingDays.OPEN).atZone(TradingDays.INDIA).toInstant();
    Duration life = series.day(last).equals(today) ? SIGNAL_LIFE : MORNING_LIFE;
    if (look.now().isAfter(from.plus(life))
        || !series.day(last).equals(today) && type != PaperType.SWING) {
      return;
    }
    List<PaperTrade> before =
        ofType(
            repository.between(look.now().minus(Duration.ofDays(21)), look.now().plus(MINUTE)),
            type);
    List<PaperTrade> mine = before.stream().filter(t -> t.market().equals(market.key())).toList();
    Instant midnight = today.atStartOfDay(TradingDays.INDIA).toInstant();
    boolean full =
        mine.stream().filter(t -> !t.openedAt().isBefore(midnight)).count() >= type.perDay();
    // A candle that closed before the last trade ended has been used.
    boolean used = mine.stream().anyMatch(t -> t.open() || signalAt.isBefore(t.closedAt()));
    double unit = strategy.unit(series, last);
    if (full || used || Double.isNaN(unit)) {
      return;
    }
    byte signal = strategy.setup().signals(strategy.params(), series)[last];
    if (signal == 0) {
      return;
    }
    LocalDate expiry =
        tradingDays.expiry(
            today, settings.contract(market.key()).expiryDay(), type == PaperType.SWING ? 1 : 0);
    open(
        market,
        type,
        strategy.play(),
        picked.by(),
        signal > 0 ? Side.BUY : Side.SELL,
        strategy.setup().words(strategy.params(), strategy.candle()),
        signalAt,
        strategy.closeBy(look.now(), expiry),
        strategy.stop() > 0 ? strategy.stop() * unit : null,
        strategy.target() > 0 ? strategy.target() * unit : null,
        look);
  }

  /** Closed candles of one length: older days from the feed, today's joined from its minutes. */
  private IndexSeries closedCandles(
      IndexSettings.Market market, CandleInterval length, Look look, LocalDate today) {
    List<Candle> days =
        candles.candles(market.feedSymbol(), CandleInterval.D1).stream()
            .filter(c -> IndexMarketData.dayOf(c).isBefore(today))
            .toList();
    if (length == CandleInterval.D1) {
      return new IndexSeries(length, days, days, List.of());
    }
    List<Candle> all =
        new ArrayList<>(
            candles.candles(market.feedSymbol(), length).stream()
                .filter(c -> IndexMarketData.dayOf(c).isBefore(today))
                .toList());
    Instant newest = look.minutes().getLast().start();
    List<Candle> minutes =
        look.minutes().stream().filter(c -> IndexMarketData.dayOf(c).equals(today)).toList();
    IndexSeries.joined(minutes, length).stream()
        .filter(c -> !newest.isBefore(c.start().plus(length.length())))
        .forEach(all::add);
    return new IndexSeries(length, all, days, List.of());
  }

  /** Scalp and intraday: both follow the same push, held for different times. */
  private void findDayTrades(
      IndexSettings.Market market,
      List<PaperTrade> running,
      List<PaperTrade> opened,
      Look look,
      LocalDate today,
      Set<PaperType> replaced) {
    Candle newest = look.minutes().getLast();
    LocalDate yesterday = tradingDays.before(today);
    List<Candle> recent = closedFives(look.minutes(), yesterday, newest.start());
    if (recent.isEmpty() || !IndexMarketData.dayOf(recent.getLast()).equals(today)) {
      return;
    }
    Optional<Candle> lastOfYesterday =
        look.minutes().stream()
            .filter(c -> IndexMarketData.dayOf(c).equals(yesterday))
            .reduce((a, b) -> b);
    Instant signalAt = recent.getLast().start().plus(SIGNAL_LENGTH);
    if (lastOfYesterday.isEmpty() || look.now().isAfter(signalAt.plus(SIGNAL_LIFE))) {
      return;
    }
    Optional<DayPush.Push> found = DayPush.judge(recent, lastOfYesterday.get().close());
    if (found.isEmpty()) {
      return;
    }
    DayPush.Push push = found.get();
    Instant end = today.atTime(DAY_TRADES_END).atZone(TradingDays.INDIA).toInstant();
    LocalTime time = signalAt.atZone(TradingDays.INDIA).toLocalTime();
    List<PaperTrade> scalps = ofType(opened, PaperType.SCALP);
    if (!replaced.contains(PaperType.SCALP)
        && within(time, SCALP_FROM, SCALP_TO)
        && ofType(running, PaperType.SCALP).isEmpty()
        && scalps.size() < PaperType.SCALP.perDay()
        // A candle that closed before the last scalp ended has been used.
        && scalps.stream().noneMatch(t -> signalAt.isBefore(t.closedAt()))) {
      Instant hour = look.now().plus(SCALP_LIFE);
      open(
          market,
          PaperType.SCALP,
          push.side(),
          push.reason(),
          signalAt,
          hour.isBefore(end) ? hour : end,
          push.range() * SCALP_STOP,
          push.range() * SCALP_TARGET,
          look);
    }
    List<PaperTrade> intraday = ofType(opened, PaperType.INTRADAY);
    if (!replaced.contains(PaperType.INTRADAY)
        && within(time, INTRADAY_FROM, INTRADAY_TO)
        && intraday.size() < PaperType.INTRADAY.perDay()
        && intraday.stream().noneMatch(t -> signalAt.isBefore(t.signalAt().plus(INTRADAY_GAP)))) {
      open(market, PaperType.INTRADAY, push.side(), push.reason(), signalAt, end, null, null, look);
    }
  }

  /** Swing: one at a time, looked for shortly before the close. */
  private void findSwing(
      IndexSettings.Market market, List<PaperTrade> running, Look look, LocalDate today) {
    if (!within(look.now().atZone(TradingDays.INDIA).toLocalTime(), SWING_FROM, SWING_TO)
        || !ofType(running, PaperType.SWING).isEmpty()
        || endedToday(market, look.now(), today)) {
      return;
    }
    List<Candle> days =
        candles.candles(market.feedSymbol(), CandleInterval.D1).stream()
            .filter(c -> IndexMarketData.dayOf(c).isBefore(today))
            .toList();
    double price = look.minutes().getLast().close();
    Double average = IndexMarketData.average(days, price);
    if (average == null || average == price) {
      return;
    }
    double usualDay =
        days.subList(days.size() - RANGE_DAYS, days.size()).stream()
            .mapToDouble(c -> c.high() - c.low())
            .average()
            .orElseThrow();
    boolean up = price > average;
    LocalDate expiry = tradingDays.expiry(today, settings.contract(market.key()).expiryDay(), 1);
    open(
        market,
        PaperType.SWING,
        up ? Side.BUY : Side.SELL,
        "The price is %s its 50-day average.".formatted(up ? "above" : "below"),
        today.atTime(SWING_FROM).atZone(TradingDays.INDIA).toInstant(),
        expiry.atTime(TradingDays.CLOSE).atZone(TradingDays.INDIA).toInstant(),
        usualDay,
        null,
        look);
  }

  /** Whether a swing ended today; the next one then waits for tomorrow, as in the test. */
  private boolean endedToday(IndexSettings.Market market, Instant now, LocalDate today) {
    Instant start = today.atStartOfDay(TradingDays.INDIA).toInstant();
    return repository.between(now.minus(Duration.ofDays(21)), now).stream()
        .filter(t -> t.market().equals(market.key()) && t.type() == PaperType.SWING)
        .anyMatch(t -> !t.open() && !t.closedAt().isBefore(start));
  }

  /** Opens a trade of a built-in rule or a plan. */
  private boolean open(
      IndexSettings.Market market,
      PaperType type,
      Side side,
      String reason,
      Instant signalAt,
      Instant closeBy,
      Double stopPoints,
      Double targetPoints,
      Look look) {
    return open(
        market,
        type,
        IndexPlay.of(type),
        null,
        side,
        reason,
        signalAt,
        closeBy,
        stopPoints,
        targetPoints,
        look);
  }

  /** Opens and stores one trade at the newest price; {@code false} when nothing was opened. */
  private boolean open(
      IndexSettings.Market market,
      PaperType type,
      IndexPlay play,
      PaperTrade.By by,
      Side side,
      String reason,
      Instant signalAt,
      Instant closeBy,
      Double stopPoints,
      Double targetPoints,
      Look look) {
    double spot = look.minutes().getLast().close();
    Instant at = look.now();
    double vix = look.vixAt(at);
    List<OptionLeg> legs = desk.open(market.key(), type, play, side, spot, vix, at);
    double risk = OptionDesk.risk(play, legs);
    if (risk <= SMALLEST_RISK || !at.isBefore(closeBy)) {
      return false;
    }
    BigDecimal entry = OptionCosts.points(spot);
    PaperTrade trade =
        new PaperTrade(
                null,
                market.key(),
                type,
                side,
                reason,
                signalAt,
                at,
                closeBy,
                market.lotSize(),
                entry,
                stopPoints == null ? null : side.ahead(entry, OptionCosts.points(-stopPoints)),
                targetPoints == null ? null : side.ahead(entry, OptionCosts.points(targetPoints)),
                legs,
                OptionCosts.points(risk * market.lotSize()),
                at,
                null,
                null,
                null,
                BigDecimal.ZERO,
                BigDecimal.ZERO)
            .by(by)
            .valued(desk.closing(legs, spot, vix, at), at);
    Optional<PaperTrade> stored = repository.add(trade);
    stored.ifPresent(t ->
        log.info(
            "Paper trade #{} {} {} ({}) {} at {}, most it can lose {} rupees: {}",
            t.id(),
            t.market(),
            t.type(),
            t.strategy(),
            t.side(),
            t.entryIndex(),
            t.maxLoss(),
            t.reason()));
    return stored.isPresent();
  }

  /** Full 5 minute candles since a day, joined from minutes; full once a later minute exists. */
  private static List<Candle> closedFives(List<Candle> minutes, LocalDate from, Instant newest) {
    TreeMap<Instant, Candle> fives = new TreeMap<>();
    for (Candle c : minutes) {
      if (!IndexMarketData.dayOf(c).isBefore(from)) {
        Instant start = CandleInterval.M5.startOf(c.start());
        fives.merge(start, new Candle(start, c.open(), c.high(), c.low(), c.close()), Candle::with);
      }
    }
    return fives.values().stream()
        .filter(c -> !newest.isBefore(c.start().plus(SIGNAL_LENGTH)))
        .toList();
  }

  /** Trades of one kind. */
  private static List<PaperTrade> ofType(List<PaperTrade> trades, PaperType type) {
    return trades.stream().filter(t -> t.type() == type).toList();
  }

  /** Whether a time lies in a window, both ends included. */
  private static boolean within(LocalTime time, LocalTime from, LocalTime to) {
    return !time.isBefore(from) && !time.isAfter(to);
  }
}
