package ai.tradepilot.journal.owntrades;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.journal.owntrades.OwnTradesReport.Finding;
import ai.tradepilot.journal.owntrades.OwnTradesReport.Habit;
import ai.tradepilot.journal.owntrades.OwnTradesReport.Split;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Which trades show a habit, and when a habit is called costly. */
class HabitFinderTest {

  @Test
  void marksTradesThatFollowALoss() {
    OwnTradesReport report =
        new HistoryFiles()
            .trade("2026-01-05 10:00:00", "2026-01-05 10:05:00", 1000, 50000, 49900)
            // Ten minutes later and twice the size.
            .trade("2026-01-05 10:15:00", "2026-01-05 10:20:00", 2000, 50000, 50100)
            // The last trade was a win now.
            .trade("2026-01-05 10:21:00", "2026-01-05 10:25:00", 3000, 50000, 50100)
            .analyse();

    assertThat(report.trades())
        .extracting(OwnTradesReport.TradeLine::habits)
        .containsExactly(
            List.of(), List.of(HabitKey.QUICK_RETURN, HabitKey.BIGGER_AFTER_LOSS), List.of());
  }

  @Test
  void countsLossesAndTradesPerIndianDay() {
    HistoryFiles files = new HistoryFiles();
    for (int hour = 10; hour < 17; hour++) {
      files.trade(
          "2026-01-05 " + hour + ":00:00", "2026-01-05 " + hour + ":30:00", 1000, 50000, 49900);
    }
    files.trade("2026-01-06 00:10:00", "2026-01-06 00:20:00", 1000, 50000, 49900);
    OwnTradesReport report = files.analyse();

    // Newest first: the trade after midnight, then the seven of the day before.
    assertThat(report.trades())
        .extracting(t -> t.habits().contains(HabitKey.MANY_TRADES))
        .containsExactly(false, true, true, false, false, false, false, false);
    assertThat(report.trades())
        .extracting(t -> t.habits().contains(HabitKey.AFTER_LOSSES))
        .containsExactly(false, true, true, true, true, false, false, false);
    assertThat(report.totals().tradingDays()).isEqualTo(2);
    assertThat(report.totals().mostTradesInADay()).isEqualTo(7);
  }

  @Test
  void callsAHabitCostlyOnlyWhenThoseTradesDidWorse() {
    // Every pair: a loss, then a quick return. Quick returns lose 300 in one file, 20 in the other.
    Habit worse = quickReturns(49700);
    Habit better = quickReturns(49980);

    assertThat(worse.finding()).isEqualTo(Finding.COSTLY);
    assertThat(worse.trades()).isEqualTo(6);
    assertThat(worse.cost()).isEqualByComparingTo("1812");
    assertThat(worse.couldBeChance()).isFalse();
    assertThat(better.finding()).isEqualTo(Finding.FINE);
    assertThat(better.cost()).isEqualByComparingTo("0");
  }

  @Test
  void saysWhenTooFewTradesOrNoFileToJudge() {
    OwnTradesReport report =
        new HistoryFiles()
            .trade("2026-01-05 10:00:00", "2026-01-05 10:05:00", 1000, 50000, 49900)
            .trade("2026-01-05 10:10:00", "2026-01-05 10:20:00", 1000, 50000, 49900)
            .analyse();

    assertThat(habit(report, HabitKey.QUICK_RETURN).finding()).isEqualTo(Finding.TOO_FEW);
    assertThat(habit(report, HabitKey.NO_STOP).finding()).isEqualTo(Finding.NOT_CHECKED);
    assertThat(habit(report, HabitKey.LIQUIDATED).finding()).isEqualTo(Finding.FINE);
  }

  @Test
  void measuresFeesAndLossesLargerThanTheAverageWin() {
    HistoryFiles files = new HistoryFiles();
    for (int day = 10; day < 15; day++) {
      files.trade(
          "2026-01-" + day + " 10:00:00", "2026-01-" + day + " 10:05:00", 1000, 50000, 50007);
      files.trade(
          "2026-01-" + day + " 12:00:00", "2026-01-" + day + " 12:05:00", 1000, 50000, 49987);
    }
    OwnTradesReport report = files.analyse();

    // Wins 5 after fees, losses 15: each loss is 10 larger. Ten trades paid 2 in fees each.
    assertThat(habit(report, HabitKey.BIG_LOSSES).cost()).isEqualByComparingTo("50");
    assertThat(habit(report, HabitKey.FEES).cost()).isEqualByComparingTo("20");
    assertThat(report.habits().getFirst().key()).isEqualTo(HabitKey.BIG_LOSSES);
    assertThat(report.splits().get(Split.HOUR))
        .extracting(OwnTradesReport.GroupLine::key)
        .containsExactly("H08", "H12");
    assertThat(report.splits().get(Split.SIZE)).isEmpty();
  }

  /** Six days with a loss of about 100 followed ten minutes later by another trade. */
  private static Habit quickReturns(int secondExit) {
    HistoryFiles files = new HistoryFiles();
    for (int day = 10; day < 16; day++) {
      String date = "2026-01-" + day;
      files.trade(date + " 10:00:00", date + " 10:05:00", 1000, 50000, 49900 + day);
      files.trade(date + " 10:15:00", date + " 10:20:00", 1000, 50000, secondExit);
    }
    return habit(files.analyse(), HabitKey.QUICK_RETURN);
  }

  private static Habit habit(OwnTradesReport report, HabitKey key) {
    return report.habits().stream().filter(h -> h.key() == key).findFirst().orElseThrow();
  }
}
