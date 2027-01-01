package ai.tradepilot.workshop;

import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.schedule.SlowJobs;
import ai.tradepilot.common.strategy.LuckTest;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * The strategy league (ADR-0201): in each account every member trades on paper with the same money,
 * only on prices that came after it joined. A member moves up by results on enough trades that luck
 * would rarely give, never by a few wins; one that loses over enough trades leaves, unless the
 * account trades it: then it stays at the bottom for the trader to see. The league places no order
 * and changes nothing in use.
 */
@Service
public class League implements DisposableBean {

  private static final Logger log = LoggerFactory.getLogger(League.class);

  /** Fewest trades before a result says anything. */
  public static final int ENOUGH_TRADES = 30;

  /**
   * Luck may look this good at most this often, in percent. Stricter than in a search, because the
   * table is looked at again and again, and every look is another chance for luck.
   */
  public static final double MAX_LUCK_PCT = 2;

  /** Most members per market and trade type. */
  static final int PLACES = 6;

  /** Most finds of one search that join per market and trade type. */
  private static final int NEW_PER_SEARCH = 3;

  /** Where a member stands. */
  public enum Level {
    /** In profit over enough trades, and luck would rarely do as well. */
    PROVEN,
    /** In profit over enough trades, but it can still be luck. */
    AHEAD,
    /** Too few trades to say anything. */
    STARTING,
    /** No profit after enough trades, but the account trades it, so it stays. */
    BEHIND,
    /** It left. */
    OUT
  }

  /**
   * One line of the table.
   *
   * @param member the strategy and its trades
   * @param level where it stands
   * @param result its trades in numbers
   * @param money its money now
   * @param luckPct how often the best of all members would look as good by luck, or {@code null}
   *     while there are too few trades
   * @param curve running sum of its results
   */
  public record Row(
      LeagueMember member,
      Level level,
      Slice result,
      double money,
      Double luckPct,
      List<Finding.Point> curve) {}

  private final StrategyAccounts accounts;
  private final LeagueStore store;
  private final WorkshopSettings settings;
  private final Clock clock;
  private final AtomicBoolean running = new AtomicBoolean();
  private final ExecutorService executor =
      Executors.newSingleThreadExecutor(r -> {
        Thread t = new Thread(r, "strategy-league");
        t.setDaemon(true);
        return t;
      });

  /**
   * @param accounts the accounts
   * @param store stored members and trades
   * @param settings whether the league runs by itself
   * @param clock time source
   */
  public League(
      StrategyAccounts accounts, LeagueStore store, WorkshopSettings settings, Clock clock) {
    this.accounts = accounts;
    this.store = store;
    this.settings = settings;
    this.clock = clock;
  }

  /** Plays every member up to now, in the background so it never holds up a trading job. */
  @Scheduled(
      initialDelayString = "${tradepilot.workshop.league-first:PT3M}",
      fixedDelayString = "${tradepilot.workshop.league-every:PT30M}",
      scheduler = SlowJobs.SCHEDULER)
  public void refresh() {
    if (settings.enabled() && running.compareAndSet(false, true)) {
      executor.execute(() -> {
        try {
          accounts.all().forEach(this::playAll);
        } finally {
          running.set(false);
        }
      });
    }
  }

  /** Brings one account's league up to date. */
  void playAll(StrategyAccount account) {
    Set<String> inUse = new HashSet<>();
    try {
      Instant now = clock.instant();
      for (StrategyCard card : account.regulars()) {
        store.join(account.key(), card, now);
        inUse.add(card.id());
      }
      offer(account, account.hopefuls(), now);
    } catch (RuntimeException e) {
      log.warn("{}: no strategies added to the league: {}", account.key(), e.getMessage());
    }
    for (LeagueMember member : store.members(account.key())) {
      if (!member.active()) {
        continue;
      }
      try {
        play(account, member, inUse.contains(member.card().id()));
      } catch (RuntimeException e) {
        // Nothing is lost: the next round plays from the same moment.
        log.warn("{} not played in the league: {}", member.card().name(), e.getMessage());
      }
    }
  }

  /** Adds a member's new trades, and lets it go when it lost over enough of them. */
  private void play(StrategyAccount account, LeagueMember member, boolean inUse) {
    List<PlayedTrade> known = member.trades();
    Instant after = known.isEmpty() ? member.joinedAt() : known.getLast().closedAt();
    List<PlayedTrade> added =
        account.playSince(member.card(), member.joinedAt()).stream()
            .filter(t -> !t.openedAt().isBefore(after))
            .toList();
    if (!added.isEmpty()) {
      store.add(member.id(), added);
    }
    List<PlayedTrade> all = new ArrayList<>(known);
    all.addAll(added);
    Slice result = Slice.of(all);
    log.debug("{} has {} league trades", member.card().name(), result.trades());
    if (!inUse && result.trades() >= ENOUGH_TRADES && result.total() <= 0) {
      store.leave(member.id(), clock.instant());
      log.info(
          "{} leaves the {} league: no profit after {} trades",
          member.card().name(),
          account.key(),
          result.trades());
    }
  }

  /**
   * Lets the best finds of a search join while there is room. Those that lost on newer prices stay
   * out; the trader can still add one.
   *
   * @param account the account
   * @param report what the search found
   */
  void welcome(StrategyAccount account, SearchReport report) {
    Instant now = clock.instant();
    account.regulars().forEach(card -> store.join(account.key(), card, now));
    offer(
        account,
        report.findings().stream()
            .filter(f -> f.verdict() != Verdict.FAILED)
            .map(Finding::card)
            .toList(),
        now);
  }

  /** Lets the best of some strategies join, as far as their places have room. */
  private void offer(StrategyAccount account, List<StrategyCard> cards, Instant now) {
    Map<String, List<StrategyCard>> places =
        cards.stream().collect(Collectors.groupingBy(League::place));
    places.forEach((place, some) -> {
      int room = PLACES - membersAt(account.key(), place);
      some.stream()
          .limit(Math.min(NEW_PER_SEARCH, Math.max(0, room)))
          .forEach(card -> store.join(account.key(), card, now));
    });
  }

  /**
   * Adds one strategy because the trader wants it there.
   *
   * @param account key of the account
   * @param card the strategy
   * @return {@code false} when its place is full
   */
  public boolean add(String account, StrategyCard card) {
    if (membersAt(account, place(card)) >= PLACES) {
      return false;
    }
    store.join(account, card, clock.instant());
    return true;
  }

  /**
   * Takes a strategy out. Its trades stay in the record.
   *
   * @param account key of the account
   * @param memberId the member
   * @return {@code false} when there is no such member
   */
  public boolean remove(String account, long memberId) {
    Optional<LeagueMember> member =
        store.members(account).stream().filter(m -> m.id() == memberId && m.active()).findFirst();
    member.ifPresent(m -> store.leave(m.id(), clock.instant()));
    return member.isPresent();
  }

  /**
   * The table, best first.
   *
   * @param account the account
   * @return one line per member, those that left last
   */
  public List<Row> table(StrategyAccount account) {
    List<LeagueMember> members = store.members(account.key());
    if (members.isEmpty()) {
      return List.of();
    }
    long from =
        members.stream().mapToLong(m -> m.joinedAt().getEpochSecond()).min().orElseThrow() - 1;
    long to = Math.max(from + 1, clock.instant().getEpochSecond());
    LuckTest luck = new LuckTest(from, to, StrategyJudge.BLOCK_DAYS);
    // Also those that left: leaving them out would make the rest look better than they are.
    members.forEach(m -> luck.add(m.trades()));
    return members.stream()
        .map(m -> row(account.stake(), m, luck))
        .sorted(
            Comparator.comparing(Row::level)
                .thenComparing(r -> -r.money())
                .thenComparing(r -> r.member().id()))
        .toList();
  }

  /** Works out one line. */
  private static Row row(StrategyAccount.Stake stake, LeagueMember member, LuckTest luck) {
    Slice result = Slice.of(member.trades());
    Double luckPct = luck.luckPct(member.trades());
    Level level =
        !member.active()
            ? Level.OUT
            : result.trades() < ENOUGH_TRADES
                ? Level.STARTING
                : result.total() <= 0
                    ? Level.BEHIND
                    : luckPct != null && luckPct <= MAX_LUCK_PCT ? Level.PROVEN : Level.AHEAD;
    return new Row(
        member,
        level,
        result,
        stake.start() + stake.perTrade() * result.total(),
        luckPct,
        StrategyJudge.curve(member.trades()));
  }

  /** Active members of one market and trade type. */
  private int membersAt(String account, String place) {
    return (int)
        store.members(account).stream()
            .filter(m -> m.active() && place(m.card()).equals(place))
            .count();
  }

  private static String place(StrategyCard card) {
    TradingStyle type = card.type();
    return card.market() + "|" + type;
  }

  /** Stops the background thread. */
  @Override
  public void destroy() {
    executor.shutdownNow();
  }
}
