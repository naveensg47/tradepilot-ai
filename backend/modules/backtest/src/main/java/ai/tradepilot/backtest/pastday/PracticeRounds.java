package ai.tradepilot.backtest.pastday;

import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * The morning practice (ADR-0205): one hidden past day for each account and day, scored, with a
 * streak. The day is picked when the user starts, so nothing runs for someone who does not
 * practise, and nothing here asks the AI.
 */
@Service
public class PracticeRounds {

  private static final Logger log = LoggerFactory.getLogger(PracticeRounds.class);

  private static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

  private final PastDayService days;
  private final PastDayGames games;
  private final PracticeRepository stored;
  private final Clock clock;

  /**
   * @param days the markets of every account
   * @param games picks hidden days and stores results
   * @param stored the rounds
   * @param clock time source
   */
  public PracticeRounds(
      PastDayService days, PastDayGames games, PracticeRepository stored, Clock clock) {
    this.days = days;
    this.games = games;
    this.stored = stored;
    this.clock = clock;
  }

  /**
   * Where the user's practice stands.
   *
   * @param on today in India
   * @param streak days in a row with a finished round
   * @param best the longest such row ever
   * @param rounds all rounds, newest first
   */
  public record Standing(LocalDate on, int streak, int best, List<PracticeRound> rounds) {}

  /**
   * Reads the standing. Fast: no prices are loaded.
   *
   * @param userId who practises
   * @param account {@code DELTA} or {@code ZERODHA}
   * @return streak and rounds
   */
  public Standing standing(UUID userId, String account) {
    LocalDate today = today();
    List<PracticeRound> rounds = stored.rounds(userId, account);
    Set<LocalDate> done =
        rounds.stream()
            .filter(PracticeRound::done)
            .map(PracticeRound::on)
            .collect(Collectors.toSet());
    // Today may still come, so a missing round today does not end the row.
    int streak = row(done, done.contains(today) ? today : today.minusDays(1));
    int best = done.stream().mapToInt(day -> row(done, day)).max().orElse(0);
    return new Standing(today, streak, best, rounds);
  }

  /**
   * Today's round; picked now when there is none yet.
   *
   * @param userId who practises
   * @param account {@code DELTA} or {@code ZERODHA}
   * @return the round
   * @throws IllegalArgumentException for an unknown account
   * @throws IllegalStateException when no day can be played
   */
  public PracticeRound start(UUID userId, String account) {
    LocalDate today = today();
    PracticeRound known = find(userId, account, today);
    if (known != null) {
      return known;
    }
    List<String> markets =
        days.markets().stream()
            .filter(m -> m.account().equals(account))
            .map(DayMarket::key)
            .toList();
    if (markets.isEmpty()) {
      throw new IllegalArgumentException("Unknown account: " + account);
    }
    // The markets take turns. When one has no day left, the next one steps in.
    IllegalStateException none = null;
    for (int i = 0; i < markets.size(); i++) {
      String market = markets.get((int) ((today.toEpochDay() + i) % markets.size()));
      try {
        LocalDate day = games.hidden(userId, market);
        stored.add(new PracticeRound(userId, account, today, market, day, null), clock.instant());
        log.info("Practice round of {} picked: {}", today, market);
        // Two tabs may start at once; the first pick counts for both.
        return find(userId, account, today);
      } catch (IllegalStateException e) {
        none = e;
      }
    }
    throw none;
  }

  private PracticeRound find(UUID userId, String account, LocalDate on) {
    return stored.rounds(userId, account).stream()
        .filter(r -> r.on().equals(on))
        .findFirst()
        .orElse(null);
  }

  private LocalDate today() {
    return clock.instant().atZone(INDIA).toLocalDate();
  }

  /** Finished days in a row up to a day. A weekend without practice does not end the row. */
  static int row(Set<LocalDate> done, LocalDate last) {
    int count = 0;
    for (LocalDate day = last; ; day = day.minusDays(1)) {
      if (done.contains(day)) {
        count++;
      } else if (day.getDayOfWeek() != DayOfWeek.SATURDAY
          && day.getDayOfWeek() != DayOfWeek.SUNDAY) {
        return count;
      }
    }
  }
}
