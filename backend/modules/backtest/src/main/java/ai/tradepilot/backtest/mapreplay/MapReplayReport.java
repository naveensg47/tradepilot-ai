package ai.tradepilot.backtest.mapreplay;

import java.time.Instant;
import java.util.List;
import java.util.Map;

/**
 * The trade-map replay over a period (ADR-0063, Phase A).
 *
 * @param since earliest arming time replayed
 * @param ranAt when the replay ran
 * @param days days replayed
 * @param windows one summary per {@link ReplayWindow}
 * @param bySymbol as-lived results per instrument (plan rule)
 * @param bySetup as-lived results per kind of setup (plan rule)
 * @param byConviction as-lived results per conviction (plan rule)
 * @param byLiveEnd to-expiry results by how the idea ended live (plan rule): shows what replaced or
 *     chased ideas would have done
 * @param costs the costs used, per instrument
 * @param timeStopMinutes minutes before TP1 after which a replayed trade closes
 * @param maxHoldHours longest a replayed trade is held
 * @param ideas every idea's as-lived result, newest first, at most {@link
 *     MapReplaySummary#IDEA_ROWS}
 */
public record MapReplayReport(
    Instant since,
    Instant ranAt,
    int days,
    List<WindowSummary> windows,
    List<Split> bySymbol,
    List<Split> bySetup,
    List<Split> byConviction,
    List<Split> byLiveEnd,
    Map<String, Costs> costs,
    long timeStopMinutes,
    long maxHoldHours,
    List<ReplayResult> ideas) {

  /** Copies the collections. */
  public MapReplayReport {
    windows = List.copyOf(windows);
    bySymbol = List.copyOf(bySymbol);
    bySetup = List.copyOf(bySetup);
    byConviction = List.copyOf(byConviction);
    byLiveEnd = List.copyOf(byLiveEnd);
    costs = Map.copyOf(costs);
    ideas = List.copyOf(ideas);
  }

  /**
   * One window's counts and results.
   *
   * @param window which window
   * @param ideas ideas replayed
   * @param noData ideas without candles
   * @param notTriggered ideas whose trigger never traded
   * @param stoppedFirst ideas dropped because the stop came first
   * @param chased ideas dropped by the no-chase rule
   * @param stillOpen trades still open when the candles ran out
   * @param tp1Rule results closing everything at TP1
   * @param planRule results with half at TP1 and the rest at TP2
   */
  public record WindowSummary(
      ReplayWindow window,
      int ideas,
      int noData,
      int notTriggered,
      int stoppedFirst,
      int chased,
      int stillOpen,
      Stats tp1Rule,
      Stats planRule) {}

  /**
   * Results of finished trades, after costs.
   *
   * @param trades finished trades
   * @param wins trades with a profit
   * @param winRatePct wins out of trades, or {@code null} without trades
   * @param averageR expectancy per trade in R, or {@code null}
   * @param lowR lower end of the 95% range of the expectancy, or {@code null} under {@link
   *     MapReplaySummary#MIN_TRADES_FOR_RANGE} trades
   * @param highR upper end of the same range, or {@code null}
   * @param totalR sum of R
   * @param netPointsBySymbol sum of points after costs per instrument
   */
  public record Stats(
      int trades,
      int wins,
      Double winRatePct,
      Double averageR,
      Double lowR,
      Double highR,
      double totalR,
      Map<String, Double> netPointsBySymbol) {

    /** Copies the map. */
    public Stats {
      netPointsBySymbol = Map.copyOf(netPointsBySymbol);
    }
  }

  /**
   * Results of one group.
   *
   * @param key the group (symbol, setup type, conviction or live end)
   * @param ideas ideas in the group
   * @param trades finished trades
   * @param winRatePct wins out of trades, or {@code null}
   * @param averageR expectancy per trade in R, or {@code null}
   * @param totalR sum of R
   */
  public record Split(
      String key, int ideas, int trades, Double winRatePct, Double averageR, double totalR) {}

  /**
   * Costs applied to one instrument.
   *
   * @param makerFeePct maker fee, percent of notional
   * @param takerFeePct taker fee, percent of notional
   * @param feeTaxPct tax on fees, percent
   * @param slippagePoints points lost on each market fill
   */
  public record Costs(
      double makerFeePct, double takerFeePct, double feeTaxPct, double slippagePoints) {}
}
