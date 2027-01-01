package ai.tradepilot.api.workshop;

import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.workshop.Finding;
import ai.tradepilot.workshop.League;
import ai.tradepilot.workshop.LeagueMember;
import ai.tradepilot.workshop.SearchReport;
import ai.tradepilot.workshop.SearchRun;
import ai.tradepilot.workshop.Slice;
import ai.tradepilot.workshop.StrategyAccount;
import ai.tradepilot.workshop.StrategyAccounts;
import ai.tradepilot.workshop.StrategyCard;
import ai.tradepilot.workshop.StrategyFinder;
import ai.tradepilot.workshop.StrategyShelf;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Finding, using and comparing strategies, the same for every broker account (ADR-0201). Nothing
 * here places an order. Requires a signed-in user.
 */
@RestController
@RequestMapping("/api/v1/accounts/{account}")
public class StrategyWorkshopController {

  private final StrategyAccounts accounts;
  private final StrategyShelf shelf;
  private final StrategyFinder finder;
  private final League league;

  /**
   * @param accounts every account
   * @param shelf strategies in use
   * @param finder searches
   * @param league the league
   */
  public StrategyWorkshopController(
      StrategyAccounts accounts, StrategyShelf shelf, StrategyFinder finder, League league) {
    this.accounts = accounts;
    this.shelf = shelf;
    this.finder = finder;
    this.league = league;
  }

  /**
   * Everything the Strategies pages of an account show.
   *
   * @param account key of the account
   * @return places, the newest search and what was found
   */
  @GetMapping("/strategies")
  public StrategiesView strategies(@PathVariable String account) {
    StrategyAccount a = searching(account);
    List<SlotDto> slots = new ArrayList<>();
    for (StrategyAccount.Market market : a.markets()) {
      for (TradingStyle type : TradingStyle.values()) {
        slots.add(
            new SlotDto(
                market.key(),
                type,
                a.builtIns().stream()
                    .filter(b -> b.card().market().equals(market.key()) && b.card().type() == type)
                    .map(b -> new InUseDto(b.card(), b.pastTest(), null))
                    .findFirst()
                    .orElse(null),
                shelf
                    .inUse(account, market.key(), type)
                    .map(u -> new InUseDto(u.card(), u.pastTest(), u.adoptedAt()))
                    .orElse(null)));
      }
    }
    return new StrategiesView(
        a.markets(),
        slots,
        finder.newest(account).map(StrategyWorkshopController::search).orElse(null),
        finder.newestDone(account).map(r -> new FoundDto(r.finishedAt(), r.report())).orElse(null));
  }

  /**
   * Starts a search in the background.
   *
   * @param account key of the account
   */
  @PostMapping("/strategies/search")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void search(@PathVariable String account) {
    if (!finder.start(searching(account))) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, "A search is already running.");
    }
  }

  /**
   * Uses a strategy in its market and trade type.
   *
   * @param account key of the account
   * @param strategyId a strategy of the newest search or of the league
   * @return its card
   */
  @PutMapping("/strategies/{strategyId}/use")
  public StrategyCard use(@PathVariable String account, @PathVariable String strategyId) {
    searching(account);
    try {
      return shelf.adopt(account, strategyId).orElseThrow(StrategyWorkshopController::unknown);
    } catch (IllegalStateException e) {
      throw new ResponseStatusException(HttpStatus.CONFLICT, e.getMessage());
    }
  }

  /**
   * Goes back to the account's own rule in one place.
   *
   * @param account key of the account
   * @param market key of the market
   * @param type trade type
   */
  @DeleteMapping("/strategies/in-use/{market}/{type}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void stop(
      @PathVariable String account, @PathVariable String market, @PathVariable TradingStyle type) {
    searching(account);
    if (!shelf.stop(account, market, type)) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No strategy was picked there.");
    }
  }

  /**
   * The league table.
   *
   * @param account key of the account
   * @return the table with its rules
   */
  @GetMapping("/league")
  public LeagueView league(@PathVariable String account) {
    StrategyAccount a = account(account);
    Set<String> trading = trading(a);
    return new LeagueView(
        a.markets(),
        a.stake(),
        League.ENOUGH_TRADES,
        League.MAX_LUCK_PCT,
        a.searches(),
        league.table(a).stream().map(r -> row(r, trading)).toList());
  }

  /**
   * Lets a strategy of the newest search join the league.
   *
   * @param account key of the account
   * @param strategyId the strategy
   */
  @PutMapping("/league/{strategyId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void join(@PathVariable String account, @PathVariable String strategyId) {
    searching(account);
    Finding found =
        shelf.found(account, strategyId).orElseThrow(StrategyWorkshopController::unknown);
    if (!league.add(account, found.card())) {
      throw new ResponseStatusException(
          HttpStatus.CONFLICT, "This part of the league is full. Take another strategy out first.");
    }
  }

  /**
   * Takes a member out of the league. Its trades stay in the record.
   *
   * @param account key of the account
   * @param memberId the member
   */
  @DeleteMapping("/league/members/{memberId}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  public void leave(@PathVariable String account, @PathVariable long memberId) {
    account(account);
    if (!league.remove(account, memberId)) {
      throw new ResponseStatusException(HttpStatus.NOT_FOUND, "It is not in the league.");
    }
  }

  /**
   * Ids of the strategies that trade now. A built-in rule rests where the trader picked another.
   */
  private Set<String> trading(StrategyAccount a) {
    Set<String> resting =
        a.builtIns().stream()
            .map(StrategyAccount.BuiltIn::card)
            .filter(c ->
                shelf
                    .inUse(a.key(), c.market(), c.type())
                    .filter(u -> !u.card().id().equals(c.id()))
                    .isPresent())
            .map(StrategyCard::id)
            .collect(Collectors.toSet());
    return a.regulars().stream()
        .map(StrategyCard::id)
        .filter(id -> !resting.contains(id))
        .collect(Collectors.toSet());
  }

  private StrategyAccount account(String key) {
    return accounts
        .find(key)
        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Unknown account."));
  }

  /** An account whose strategies are found and picked here; Delta has its own pages for that. */
  private StrategyAccount searching(String key) {
    StrategyAccount a = account(key);
    if (!a.searches()) {
      throw new ResponseStatusException(
          HttpStatus.NOT_FOUND, "This account finds its strategies elsewhere.");
    }
    return a;
  }

  private static ResponseStatusException unknown() {
    return new ResponseStatusException(
        HttpStatus.NOT_FOUND, "This strategy is no longer listed. Reload the page.");
  }

  private static SearchDto search(SearchRun run) {
    return new SearchDto(run.status(), run.progress(), run.startedAt(), run.finishedAt());
  }

  private static RowDto row(League.Row r, Set<String> trading) {
    LeagueMember m = r.member();
    return new RowDto(
        m.id(),
        m.card(),
        r.level(),
        trading.contains(m.card().id()),
        m.joinedAt(),
        m.leftAt(),
        r.result(),
        r.money(),
        r.luckPct(),
        r.curve());
  }

  /**
   * The Strategies pages of an account.
   *
   * @param markets its markets
   * @param slots one place per market and trade type
   * @param search the newest search, or {@code null} before the first
   * @param found what the newest finished search found, or {@code null}
   */
  public record StrategiesView(
      List<StrategyAccount.Market> markets,
      List<SlotDto> slots,
      SearchDto search,
      FoundDto found) {}

  /**
   * One market and trade type.
   *
   * @param market key of the market
   * @param type trade type
   * @param builtIn the account's own rule, or {@code null}
   * @param picked the strategy the trader picked instead, or {@code null}
   */
  public record SlotDto(String market, TradingStyle type, InUseDto builtIn, InUseDto picked) {}

  /**
   * A strategy of a place.
   *
   * @param card the strategy
   * @param pastTest what past prices said
   * @param since when it was picked, or {@code null} for the account's own rule
   */
  public record InUseDto(StrategyCard card, String pastTest, Instant since) {}

  /**
   * A search.
   *
   * @param status where it is
   * @param progress newest line, or why it failed
   * @param startedAt when it started
   * @param finishedAt when it ended, or {@code null}
   */
  public record SearchDto(
      SearchRun.Status status, String progress, Instant startedAt, Instant finishedAt) {}

  /**
   * A finished search.
   *
   * @param at when it ended
   * @param report what it found
   */
  public record FoundDto(Instant at, SearchReport report) {}

  /**
   * The league.
   *
   * @param markets the account's markets
   * @param stake the money everyone starts with
   * @param enoughTrades fewest trades before a result counts
   * @param maxLuckPct how often luck may look as good
   * @param picks whether a member can be put to use from here
   * @param rows best first
   */
  public record LeagueView(
      List<StrategyAccount.Market> markets,
      StrategyAccount.Stake stake,
      int enoughTrades,
      double maxLuckPct,
      boolean picks,
      List<RowDto> rows) {}

  /**
   * One member.
   *
   * @param id the member
   * @param card the strategy
   * @param level where it stands
   * @param trading whether the account trades it now
   * @param joinedAt when it joined
   * @param leftAt when it left, or {@code null}
   * @param result its trades in numbers
   * @param money its money now
   * @param luckPct how often luck would look as good, or {@code null} with too few trades
   * @param curve running sum of results
   */
  public record RowDto(
      long id,
      StrategyCard card,
      League.Level level,
      boolean trading,
      Instant joinedAt,
      Instant leftAt,
      Slice result,
      double money,
      Double luckPct,
      List<Finding.Point> curve) {}
}
