package ai.tradepilot.journal.owntrades;

import static org.assertj.core.api.Assertions.assertThat;

import ai.tradepilot.journal.owntrades.OwnTradesReport.TradeLine;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Whole trades from single fills: partial fills, reversals, open positions, funding and stops. */
class TradeRebuilderTest {

  @Test
  void joinsPartialFillsAndTakesOffCosts() {
    OwnTradesReport report =
        new HistoryFiles()
            .asset("2026-01-05 09:00:00", "deposit", "", "500", "500")
            .fill("2026-01-05 10:00:00", "BTCUSD", "normal", "sell", 400, "50000", "a")
            .fill("2026-01-05 10:00:00", "BTCUSD", "normal", "sell", 600, "50100", "a")
            .asset("2026-01-05 13:30:00", "funding", "BTCUSD", "-0.50", "498")
            .fill("2026-01-05 14:00:00", "BTCUSD", "normal", "buy", 1000, "49960", "b")
            .asset("2026-01-05 14:00:01", "cashflow", "BTCUSD", "100", "598")
            .analyse();

    TradeLine trade = report.trades().getFirst();
    assertThat(report.trades()).hasSize(1);
    assertThat(trade.side()).isEqualTo("SHORT");
    assertThat(trade.entryPrice()).isEqualByComparingTo("50060");
    assertThat(trade.fees()).isEqualByComparingTo("3");
    // 100 dollars of price, less 3 fees and 0.50 funding.
    assertThat(trade.net()).isEqualByComparingTo("96.50");
    assertThat(trade.timesBalance()).isEqualTo(100.2);
    assertThat(trade.habits()).isEmpty();
    assertThat(report.accountDifference()).isEqualByComparingTo("0");
    assertThat(report.totals().deposited()).isEqualByComparingTo("500");
  }

  @Test
  void aFillThatTurnsThePositionEndsOneTradeAndStartsTheNext() {
    OwnTradesReport report =
        new HistoryFiles()
            .fill("2026-01-05 10:00:00", "buy", 1000, "50000")
            .fill("2026-01-05 10:05:00", "sell", 3000, "50010")
            .fill("2026-01-05 10:10:00", "buy", 2000, "50000")
            .analyse();

    assertThat(report.trades()).extracting(TradeLine::side).containsExactly("SHORT", "LONG");
    assertThat(report.totals().gross()).isEqualByComparingTo("30");
    assertThat(report.totals().fees()).isEqualByComparingTo("3");
    assertThat(report.totals().net()).isEqualByComparingTo("27");
  }

  @Test
  void leavesOutOpenPositionsAndCoinPurchases() {
    OwnTradesReport report =
        new HistoryFiles()
            .fill("2026-01-05 09:00:00", "BTC_INR", "normal", "sell", 1, "4000000", "spot")
            .trade("2026-01-05 10:00:00", "2026-01-05 10:05:00", 1000, 50000, 50010)
            .fill("2026-01-05 11:00:00", "buy", 1000, "50000")
            .analyse();

    assertThat(report.totals().trades()).isEqualTo(1);
    assertThat(report.stillOpen()).containsExactly("BTCUSD");
    assertThat(report.skipped()).containsExactly("BTC_INR");
    assertThat(report.accountDifference()).isNull();
  }

  @Test
  void showsTheDifferenceWhenTheFileStartsInTheMiddleOfATrade() {
    // The buy before this sell is missing, so the sell looks like a new trade.
    OwnTradesReport report =
        new HistoryFiles()
            .asset("2026-01-05 09:00:00", "deposit", "", "500", "500")
            .fill("2026-01-05 10:00:00", "sell", 1000, "50000")
            .asset("2026-01-05 10:00:00", "cashflow", "BTCUSD", "80", "580")
            .fill("2026-01-05 11:00:00", "buy", 1000, "50010")
            .asset("2026-01-05 11:00:01", "deposit", "", "1", "581")
            .analyse();

    assertThat(report.accountDifference()).isEqualByComparingTo("-90");
  }

  @Test
  void knowsWhichTradesHadAStop() {
    OwnTradesReport report =
        new HistoryFiles()
            .order("2026-01-05 10:00:00", "buy", "", "entry")
            .trade("2026-01-05 10:00:00", "2026-01-05 10:05:00", 1000, 50000, 50010)
            .order("2026-01-05 10:05:00", "sell", "49900", "stop")
            .trade("2026-01-05 11:00:00", "2026-01-05 11:05:00", 1000, 50000, 50010)
            // Delta's own liquidation order carries a trigger price, but it is not a stop.
            .fill("2026-01-05 12:00:00", "buy", 1000, "50000")
            .fill("2026-01-05 12:05:00", "BTCUSD", "liquidation", "sell", 1000, "49000", "forced")
            .order("2026-01-05 12:05:00", "sell", "49050", "forced")
            // After the last order nothing is known.
            .trade("2026-01-05 13:00:00", "2026-01-05 13:05:00", 1000, 50000, 50010)
            .analyse();

    assertThat(report.trades())
        .extracting(t -> t.habits().contains(HabitKey.NO_STOP))
        .containsExactly(false, true, true, false);
    assertThat(report.trades().get(1).habits()).contains(HabitKey.LIQUIDATED);
  }

  @Test
  void onlyANewOrderAtAWorsePriceIsAddingWhileLosing() {
    HistoryFiles oneOrder =
        new HistoryFiles()
            .fill("2026-01-05 10:00:00", "BTCUSD", "normal", "buy", 500, "50000", "a")
            .fill("2026-01-05 10:00:01", "BTCUSD", "normal", "buy", 500, "49990", "a")
            .fill("2026-01-05 10:05:00", "sell", 1000, "50000");
    HistoryFiles added =
        new HistoryFiles()
            .fill("2026-01-05 10:00:00", "BTCUSD", "normal", "buy", 500, "50000", "a")
            .fill("2026-01-05 10:02:00", "BTCUSD", "normal", "buy", 500, "49900", "b")
            .fill("2026-01-05 10:05:00", "sell", 1000, "50000");

    assertThat(List.of(oneOrder, added))
        .extracting(
            f -> f.analyse().trades().getFirst().habits().contains(HabitKey.ADDED_WHILE_LOSING))
        .containsExactly(false, true);
  }
}
