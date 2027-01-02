package ai.tradepilot.backtest.pastday;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** Past days that can be traded again, and what the strategies make of them (ADR-0200). */
@Service
public class PastDayService {

  /** Replayed days kept in memory. */
  private static final int KEPT = 12;

  /** A kept day is replayed again after this, for trades still running and changed strategies. */
  private static final Duration FRESH = Duration.ofMinutes(5);

  private final List<DayReplayer> replayers;
  private final Clock clock;

  /** A replayed day and when it was replayed. */
  private record Kept(PastDayView view, Instant at) {}

  private final Map<String, Kept> kept =
      new LinkedHashMap<>(KEPT, 0.75f, true) {
        private static final long serialVersionUID = 1L;

        @Override
        protected boolean removeEldestEntry(Map.Entry<String, Kept> eldest) {
          return size() > KEPT;
        }
      };

  /**
   * @param replayers one per kind of market
   * @param clock time source
   */
  PastDayService(List<DayReplayer> replayers, Clock clock) {
    this.replayers = List.copyOf(replayers);
    this.clock = clock;
  }

  /**
   * The markets of every account.
   *
   * @return the markets with the days that can be picked
   */
  public List<DayMarket> markets() {
    return replayers.stream().flatMap(r -> r.markets().stream()).toList();
  }

  /**
   * A day with the trades of the strategies. It costs nothing.
   *
   * @param userId whose strategies
   * @param market key of the market
   * @param day the day
   * @return the day
   * @throws IllegalArgumentException for an unknown market or day
   * @throws IllegalStateException when its prices cannot be loaded
   */
  public PastDayView view(UUID userId, String market, LocalDate day) {
    DayReplayer replayer = replayer(market, day);
    String key = userId + "/" + market + "/" + day;
    Instant now = clock.instant();
    synchronized (kept) {
      Kept known = kept.get(key);
      if (known != null && known.at().plus(FRESH).isAfter(now)) {
        return known.view();
      }
    }
    PastDayView view =
        new PastDayView(
            find(replayer, market),
            replayer.chart(market, day),
            replayer.rules(userId, market, day));
    synchronized (kept) {
      kept.put(key, new Kept(view, now));
    }
    return view;
  }

  /**
   * The options of a day (ADR-0213).
   *
   * @param market key of the market
   * @param day the day
   * @return calls and puts through the day
   * @throws IllegalArgumentException for an unknown market or day, or a market without options
   * @throws IllegalStateException when its prices cannot be loaded
   */
  public DayChain chain(String market, LocalDate day) {
    return replayer(market, day).chain(market, day);
  }

  /**
   * The hardest days of a market (ADR-0204).
   *
   * @param userId whose account
   * @param market key of the market
   * @return the days and the account's limits
   * @throws IllegalArgumentException for an unknown market
   */
  public HardDays hardest(UUID userId, String market) {
    for (DayReplayer r : replayers) {
      if (find(r, market) != null) {
        return new HardDays(r.hardest(market), r.stakes(userId));
      }
    }
    throw new IllegalArgumentException("Unknown market: " + market);
  }

  /**
   * The replayer of a market, after checking that the day can be picked.
   *
   * @param market key of the market
   * @param day the day
   * @return the replayer
   * @throws IllegalArgumentException for an unknown market or day
   */
  DayReplayer replayer(String market, LocalDate day) {
    for (DayReplayer r : replayers) {
      DayMarket found = find(r, market);
      if (found == null) {
        continue;
      }
      if (!found.days().contains(day)
          && r.hardest(market).stream().noneMatch(h -> h.day().equals(day))) {
        throw new IllegalArgumentException("Pick one of the listed days.");
      }
      return r;
    }
    throw new IllegalArgumentException("Unknown market: " + market);
  }

  private static DayMarket find(DayReplayer replayer, String market) {
    return replayer.markets().stream().filter(m -> m.key().equals(market)).findFirst().orElse(null);
  }
}
