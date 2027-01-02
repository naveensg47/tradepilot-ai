package ai.tradepilot.workshop;

import ai.tradepilot.common.domain.TradingStyle;
import java.time.Clock;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * The strategies in use: at most one per market and trade type of an account. An empty place means
 * that the account's own rule trades there.
 */
@Service
public class StrategyShelf {

  private static final Logger log = LoggerFactory.getLogger(StrategyShelf.class);

  private final AdoptionStore store;
  private final SearchStore searches;
  private final LeagueStore league;
  private final Clock clock;

  /** Read twice a minute by the paper trader, changed a few times a month. */
  private final Map<String, List<Adoption>> known = new ConcurrentHashMap<>();

  /**
   * @param store stored adoptions
   * @param searches where a strategy can come from
   * @param league the other place it can come from
   * @param clock time source
   */
  public StrategyShelf(AdoptionStore store, SearchStore searches, LeagueStore league, Clock clock) {
    this.store = store;
    this.searches = searches;
    this.league = league;
    this.clock = clock;
  }

  /**
   * Every adoption of an account, ended ones too.
   *
   * @param account key of the account
   * @return newest first
   */
  public List<Adoption> history(String account) {
    return known.computeIfAbsent(account, store::all);
  }

  /**
   * The strategy in use in one place.
   *
   * @param account key of the account
   * @param market key of the market
   * @param type trade type
   * @return the adoption, or empty when the account's own rule trades
   */
  public Optional<Adoption> inUse(String account, String market, TradingStyle type) {
    return history(account).stream()
        .filter(
            a -> a.endedAt() == null && a.card().market().equals(market) && a.card().type() == type)
        .findFirst();
  }

  /**
   * A strategy of the newest search.
   *
   * @param account key of the account
   * @param strategyId the strategy
   * @return the find, or empty
   */
  public Optional<Finding> found(String account, String strategyId) {
    return searches.newestDone(account).stream()
        .flatMap(run -> run.report().findings().stream())
        .filter(f -> f.card().id().equals(strategyId))
        .findFirst();
  }

  /**
   * Starts using a strategy from the newest search or the league. It trades from its next signal; a
   * running trade of the one before is followed to its end.
   *
   * @param account key of the account
   * @param strategyId the strategy
   * @return the adopted card, or empty when the strategy is unknown
   * @throws IllegalStateException when it lost on the prices it was not chosen on
   */
  public Optional<StrategyCard> adopt(String account, String strategyId) {
    Optional<Finding> found = found(account, strategyId);
    if (found.filter(f -> f.verdict() == Verdict.FAILED).isPresent()) {
      throw new IllegalStateException(
          "This strategy lost money on the newer prices it was not chosen on, so it cannot be used.");
    }
    Optional<StrategyCard> card =
        found
            .map(Finding::card)
            .or(() ->
                league.members(account).stream()
                    .map(LeagueMember::card)
                    .filter(c -> c.id().equals(strategyId))
                    .findFirst());
    card.ifPresent(c -> {
      store.adopt(account, c, pastTest(found.orElse(null)), clock.instant());
      known.remove(account);
      log.info("{} {} now trades {} ({})", account, c.market(), c.name(), c.type());
    });
    return card;
  }

  /**
   * Stops using the strategy of one place.
   *
   * @param account key of the account
   * @param market key of the market
   * @param type trade type
   * @return {@code false} when the place was empty
   */
  public boolean stop(String account, String market, TradingStyle type) {
    boolean stopped = store.end(account, market, type, clock.instant());
    known.remove(account);
    if (stopped) {
      log.info("{} {} {}: back to the account's own rule", account, market, type);
    }
    return stopped;
  }

  /** What the test on past prices said, in plain words. */
  static String pastTest(Finding found) {
    if (found == null) {
      return "Picked from the league. It is not among the strategies of the newest search.";
    }
    Slice s = found.unseen();
    String start =
        switch (found.verdict()) {
          case HELD_UP -> "Passed every check.";
          case PROMISING -> "Promising, not proven.";
          case FAILED -> "It lost on newer prices.";
        };
    return String.format(
        Locale.ROOT,
        "%s On prices it was not chosen on it won %d of %d trades and made %+.1f%% of the money at"
            + " risk per trade, after costs.",
        start,
        s.won(),
        s.trades(),
        100 * s.average());
  }
}
