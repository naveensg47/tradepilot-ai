package ai.tradepilot.api.indexes;

import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.indexes.IndexOptionSettings;
import ai.tradepilot.indexes.IndexSettings;
import ai.tradepilot.indexes.IndexSuggestion;
import ai.tradepilot.indexes.IndexSuggestionRepository;
import ai.tradepilot.indexes.IndexTradeFilms;
import ai.tradepilot.indexes.OptionLeg;
import ai.tradepilot.indexes.PaperTrade;
import ai.tradepilot.indexes.PaperTradeRepository;
import ai.tradepilot.indexes.PaperType;
import ai.tradepilot.indexes.Side;
import ai.tradepilot.indexes.ZerodhaStrategies;
import ai.tradepilot.workshop.Adoption;
import ai.tradepilot.workshop.StrategyShelf;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Nifty and Sensex paper trades and their results in rupees (ADR-0198): the option trades and the
 * daily futures suggestions (ADR-0195) in one list. Read only. Requires a signed-in user.
 */
@RestController
@RequestMapping("/api/v1/indexes")
public class IndexPaperTradeController {

  private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");
  private static final LocalTime OPEN = LocalTime.of(9, 15);
  private static final LocalTime CLOSE = LocalTime.of(15, 30);
  private static final int DAYS = 30;
  private static final String FUTURES = "5-day breakout (futures)";
  private static final String FUTURES_TEST =
      "Barely positive. Over 19 years of index prices it won 39 in 100 trades and made about 7% of"
          + " the money at risk per trade, too little to tell from luck. Since 2024 it lost on"
          + " Nifty.";

  private final PaperTradeRepository trades;
  private final IndexSuggestionRepository suggestions;
  private final IndexSettings indexes;
  private final IndexOptionSettings settings;
  private final StrategyShelf shelf;
  private final IndexTradeFilms films;
  private final Clock clock;

  /**
   * @param trades option trades
   * @param suggestions futures suggestions
   * @param indexes whether new futures suggestions are made
   * @param settings whether new option trades are opened
   * @param shelf strategies the trader picked (ADR-0201)
   * @param films candles around an ended trade (ADR-0206)
   * @param clock time source
   */
  public IndexPaperTradeController(
      PaperTradeRepository trades,
      IndexSuggestionRepository suggestions,
      IndexSettings indexes,
      IndexOptionSettings settings,
      StrategyShelf shelf,
      IndexTradeFilms films,
      Clock clock) {
    this.trades = trades;
    this.suggestions = suggestions;
    this.indexes = indexes;
    this.settings = settings;
    this.shelf = shelf;
    this.films = films;
    this.clock = clock;
  }

  /**
   * Paper trades, newest first.
   *
   * @param type only this kind, or all when left out
   * @param from first India date of opening, or everything when left out
   * @param to last India date of opening, or up to now when left out
   * @return the trades
   */
  @GetMapping("/trades")
  public List<TradeDto> trades(
      @RequestParam(required = false) PaperType type,
      @RequestParam(required = false) LocalDate from,
      @RequestParam(required = false) LocalDate to) {
    Instant start = from == null ? Instant.EPOCH : from.atStartOfDay(INDIA).toInstant();
    Instant end =
        to == null
            ? clock.instant().plusSeconds(60)
            : to.plusDays(1).atStartOfDay(INDIA).toInstant();
    return all(start, end).stream()
        .filter(t -> type == null || t.type().equals(type.name()))
        .toList();
  }

  /**
   * Results per rule, and per day for the last 30 days. Only ended trades count.
   *
   * @return the results
   */
  @GetMapping("/summary")
  public SummaryView summary() {
    List<TradeDto> all = all(Instant.EPOCH, clock.instant().plusSeconds(60));
    LocalDate today = clock.instant().atZone(INDIA).toLocalDate();
    List<TypeDto> types = new ArrayList<>();
    for (PaperType type : PaperType.values()) {
      boolean replaced =
          indexes.markets().stream()
              .allMatch(m ->
                  shelf
                      .inUse(ZerodhaStrategies.KEY, m.key(), TradingStyle.valueOf(type.name()))
                      .isPresent());
      types.add(
          type(
              type.name(),
              type.strategy(),
              type.pastTest(),
              settings.enabled() && !replaced,
              all,
              today));
    }
    types.addAll(adopted(all, today));
    types.add(type(PaperType.SWING.name(), FUTURES, FUTURES_TEST, indexes.enabled(), all, today));
    Map<LocalDate, List<TradeDto>> byDay =
        all.stream()
            .filter(t -> t.closedAt() != null && day(t).isAfter(today.minusDays(DAYS)))
            .collect(
                Collectors.groupingBy(
                    IndexPaperTradeController::day, TreeMap::new, Collectors.toList()));
    return new SummaryView(
        types,
        byDay.entrySet().stream()
            .map(e -> {
              ResultDto r = result(e.getValue());
              return new DayDto(e.getKey(), r.trades(), r.won(), r.netRupees());
            })
            .toList());
  }

  /**
   * An ended paper trade with the candles around it, to play it back (ADR-0206).
   *
   * @param id for example {@code P12} or {@code F7}
   * @return the trade and its candles
   * @throws ResponseStatusException 404 for an unknown trade, 409 while it is running
   */
  @GetMapping("/trades/{id}/film")
  public FilmDto film(@PathVariable String id) {
    TradeDto trade =
        all(Instant.EPOCH, clock.instant().plusSeconds(60)).stream()
            .filter(t -> t.id().equals(id))
            .findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such trade"));
    if (trade.closedAt() == null) {
      throw new ResponseStatusException(
          HttpStatus.CONFLICT, "A trade can be played back once it has ended.");
    }
    String feed =
        indexes.markets().stream()
            .filter(m -> m.key().equals(trade.market()))
            .map(IndexSettings.Market::feedSymbol)
            .findFirst()
            .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such index"));
    IndexTradeFilms.Film film = films.around(id, feed, trade.openedAt(), trade.closedAt());
    return new FilmDto(
        trade,
        film.from(),
        film.length().toSeconds(),
        film.candles().stream()
            .map(c ->
                new FilmBar(c.start().getEpochSecond(), c.open(), c.high(), c.low(), c.close()))
            .toList(),
        film.shortened() ? "Shorter candles of this time are no longer available." : null);
  }

  /** Strategies the trader picked: those in use, and older ones that traded. */
  private List<TypeDto> adopted(List<TradeDto> all, LocalDate today) {
    Map<String, TypeDto> byName = new LinkedHashMap<>();
    List<Adoption> history = shelf.history(ZerodhaStrategies.KEY);
    for (Adoption a : history) {
      String name = a.card().name();
      boolean builtIn = PaperType.valueOf(a.card().type().name()).strategy().equals(name);
      boolean used =
          history.stream().anyMatch(h -> h.endedAt() == null && h.card().name().equals(name));
      if (!builtIn && (used || all.stream().anyMatch(t -> t.strategy().equals(name)))) {
        byName.putIfAbsent(
            name,
            type(
                a.card().type().name(),
                name,
                a.pastTest(),
                settings.enabled() && used,
                all,
                today));
      }
    }
    return List.copyOf(byName.values());
  }

  /** Every trade opened in a period, from both tables, newest first. */
  private List<TradeDto> all(Instant from, Instant to) {
    List<TradeDto> all =
        new ArrayList<>(
            trades.between(from, to).stream().map(IndexPaperTradeController::trade).toList());
    suggestions.all().stream()
        .map(IndexPaperTradeController::futures)
        .filter(t -> !t.openedAt().isBefore(from) && t.openedAt().isBefore(to))
        .forEach(all::add);
    all.sort(Comparator.comparing(TradeDto::openedAt).reversed());
    return all;
  }

  /** Results of one rule. */
  private static TypeDto type(
      String type,
      String strategy,
      String pastTest,
      boolean on,
      List<TradeDto> all,
      LocalDate today) {
    List<TradeDto> mine = all.stream().filter(t -> t.strategy().equals(strategy)).toList();
    List<TradeDto> ended = mine.stream().filter(t -> t.closedAt() != null).toList();
    return new TypeDto(
        type,
        strategy,
        pastTest,
        on,
        mine.size() - ended.size(),
        result(ended.stream().filter(t -> day(t).equals(today)).toList()),
        result(ended));
  }

  /** Adds up ended trades. */
  private static ResultDto result(List<TradeDto> ended) {
    return new ResultDto(
        ended.size(),
        (int) ended.stream().filter(t -> t.netRupees().signum() > 0).count(),
        sum(ended.stream().map(TradeDto::netRupees).toList()),
        sum(ended.stream().map(TradeDto::chargesRupees).toList()));
  }

  /** Sum of amounts. */
  private static BigDecimal sum(List<BigDecimal> amounts) {
    return amounts.stream().reduce(BigDecimal.ZERO, BigDecimal::add);
  }

  /** India date on which a trade ended. */
  private static LocalDate day(TradeDto trade) {
    return trade.closedAt().atZone(INDIA).toLocalDate();
  }

  /** Converts an option trade. */
  private static TradeDto trade(PaperTrade t) {
    return new TradeDto(
        "P" + t.id(),
        t.market(),
        t.type().name(),
        t.strategy(),
        t.reason(),
        t.open() ? "OPEN" : "CLOSED",
        t.side().name(),
        t.entryIndex(),
        t.stopIndex(),
        t.targetIndex(),
        t.exitIndex(),
        t.legs().stream().map(l -> leg(l, t)).toList(),
        1,
        t.openedAt(),
        t.closedAt(),
        t.exitReason() == null ? null : t.exitReason().name(),
        t.gross(),
        t.charges(),
        t.net(),
        t.maxLoss(),
        true);
  }

  /** Converts one option. */
  private static LegDto leg(OptionLeg l, PaperTrade t) {
    return new LegDto(
        l.side().name(),
        l.call() ? "CE" : "PE",
        l.strike(),
        l.expiry(),
        t.units(),
        l.entry(),
        l.last(),
        t.open() ? null : l.last());
  }

  /** Converts a futures suggestion; its money exists once it has ended. */
  private static TradeDto futures(IndexSuggestion s) {
    BigDecimal units = BigDecimal.valueOf(s.lotSize());
    boolean ended = s.exit() != null;
    Instant opened =
        s.entryDay() == null ? s.createdAt() : s.entryDay().atTime(OPEN).atZone(INDIA).toInstant();
    BigDecimal net = ended ? s.netPoints().multiply(units) : null;
    BigDecimal charges = ended ? s.costPoints().multiply(units) : null;
    return new TradeDto(
        "F" + s.id(),
        s.market(),
        PaperType.SWING.name(),
        FUTURES,
        "A day closed beyond the %s of the 5 days before it, on the side of the 50-day average."
            .formatted(s.side() == Side.BUY ? "high" : "low"),
        s.entry() == null ? "WAITING" : ended ? "CLOSED" : "OPEN",
        s.side().name(),
        s.entry(),
        s.stop(),
        s.target(),
        s.exit(),
        List.of(
            new LegDto(
                s.side().name(), "FUT", null, null, s.lotSize(), s.entry(), s.exit(), s.exit())),
        1,
        opened,
        ended ? s.exitDay().atTime(CLOSE).atZone(INDIA).toInstant() : null,
        switch (s.state()) {
          case TARGET -> "TARGET";
          case STOPPED -> "STOP";
          default -> null;
        },
        ended ? net.add(charges) : null,
        charges,
        net,
        s.stopPoints().multiply(units),
        true);
  }

  /**
   * A trade to play back.
   *
   * @param trade the trade
   * @param from where the film starts; earlier candles are only the background
   * @param candleSeconds length of a candle
   * @param candles candles of the index, oldest first
   * @param note what to know about the prices, or {@code null}
   */
  public record FilmDto(
      TradeDto trade, Instant from, long candleSeconds, List<FilmBar> candles, String note) {}

  /** One candle; {@code time} is its start in seconds since 1970. */
  public record FilmBar(long time, double open, double high, double low, double close) {}

  /**
   * One paper trade; money in rupees.
   *
   * @param id for example {@code P12} (options) or {@code F7} (futures)
   * @param market key of the index
   * @param type {@code SCALP}, {@code INTRADAY} or {@code SWING}
   * @param strategy name of the rule
   * @param reason why it was opened
   * @param state {@code WAITING}, {@code OPEN} or {@code CLOSED}
   * @param side {@code BUY} when the index should rise, {@code SELL} when it should fall
   * @param entryIndex index price at the start
   * @param stopIndex index price that ends it with a loss, or {@code null}
   * @param targetIndex index price that ends it with a win, or {@code null}
   * @param exitIndex index price at the end, or {@code null}
   * @param legs what it holds
   * @param lots lots of each
   * @param openedAt when it was opened
   * @param closedAt when it ended, or {@code null}
   * @param exitReason {@code TARGET}, {@code STOP}, {@code TIME} or {@code EXPIRY}
   * @param grossRupees result before charges; {@code null} while unknown
   * @param chargesRupees charges
   * @param netRupees result after charges
   * @param maxLossRupees most it can lose before charges; for futures the loss at the stop, which a
   *     jump in price can exceed
   * @param estimated whether option prices are estimates
   */
  public record TradeDto(
      String id,
      String market,
      String type,
      String strategy,
      String reason,
      String state,
      String side,
      BigDecimal entryIndex,
      BigDecimal stopIndex,
      BigDecimal targetIndex,
      BigDecimal exitIndex,
      List<LegDto> legs,
      int lots,
      Instant openedAt,
      Instant closedAt,
      String exitReason,
      BigDecimal grossRupees,
      BigDecimal chargesRupees,
      BigDecimal netRupees,
      BigDecimal maxLossRupees,
      boolean estimated) {}

  /**
   * One option or future of a trade.
   *
   * @param side {@code BUY} or {@code SELL}
   * @param kind {@code FUT}, {@code CE} or {@code PE}
   * @param strike strike, or {@code null} for a future
   * @param expiry last trading day, or {@code null} for a future
   * @param units units held
   * @param entry price at the start
   * @param last newest price
   * @param exit price at the end, or {@code null}
   */
  public record LegDto(
      String side,
      String kind,
      Integer strike,
      LocalDate expiry,
      int units,
      BigDecimal entry,
      BigDecimal last,
      BigDecimal exit) {}

  /**
   * Results.
   *
   * @param types one entry per rule: the built-in ones, then picked strategies, then the futures
   *     rule
   * @param days days with ended trades, oldest first
   */
  public record SummaryView(List<TypeDto> types, List<DayDto> days) {}

  /**
   * One rule.
   *
   * @param type kind of trade
   * @param strategy name of the rule
   * @param pastTest what past prices said
   * @param on whether it opens new trades
   * @param open trades running now
   * @param today trades that ended today
   * @param total all ended trades
   */
  public record TypeDto(
      String type,
      String strategy,
      String pastTest,
      boolean on,
      int open,
      ResultDto today,
      ResultDto total) {}

  /**
   * A sum of ended trades.
   *
   * @param trades how many
   * @param won how many earned money after charges
   * @param netRupees result after charges
   * @param chargesRupees charges paid
   */
  public record ResultDto(int trades, int won, BigDecimal netRupees, BigDecimal chargesRupees) {}

  /**
   * One day.
   *
   * @param day the day
   * @param trades trades that ended
   * @param won how many earned money after charges
   * @param netRupees result after charges
   */
  public record DayDto(LocalDate day, int trades, int won, BigDecimal netRupees) {}
}
