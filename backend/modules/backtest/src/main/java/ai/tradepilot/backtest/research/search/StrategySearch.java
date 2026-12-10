package ai.tradepilot.backtest.research.search;

import ai.tradepilot.backtest.research.engine.Bars;
import ai.tradepilot.backtest.research.engine.CostModel;
import ai.tradepilot.backtest.research.engine.ExitPlan;
import ai.tradepilot.backtest.research.engine.FastSimulator;
import ai.tradepilot.backtest.research.engine.IndicatorCache;
import ai.tradepilot.backtest.research.engine.SetupRules;
import ai.tradepilot.backtest.research.engine.SimulatedTrade;
import ai.tradepilot.backtest.research.engine.SliceStats;
import ai.tradepilot.backtest.research.engine.TradingRules;
import ai.tradepilot.backtest.research.search.ResearchSettings.PointGrid;
import ai.tradepilot.backtest.research.search.ResearchSettings.StyleGrid;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.strategy.SetupFamily;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;

/**
 * The strategy search itself, as a pure function of candles and settings (ADR-0030). No AI calls,
 * no database.
 *
 * <p>For each instrument the history is split in two: the older {@code 100 - holdoutPct}% is the
 * <b>training</b> part and the newest {@code holdoutPct}% is the <b>unseen</b> part. Every
 * combination of style, candle size, setup family, parameters, stop, target and break-even rule is
 * replayed once over the whole history. Strategies are <b>chosen only by their training results</b>
 * (expectancy times the square root of the trade count, which favours an edge that shows up often
 * over a lucky few trades). Only then are the chosen ones judged on the unseen months, which played
 * no part in choosing them; that is the honest estimate of how they do on markets they have not
 * seen, including the current one.
 */
public final class StrategySearch {

  /** Candles skipped at the start so the slowest indicator (EMA 200) has settled. */
  public static final int WARM_UP = 600;

  /** Length of a "quarter" for the consistency count. */
  static final long QUARTER_SECONDS = 91L * 86_400;

  /** Length of the "recent" window. */
  static final long RECENT_SECONDS = 90L * 86_400;

  private static final int CURVE_POINTS = 120;
  private static final double[] BREAK_EVEN_CHOICES = {0, 1.0};

  private final ResearchSettings settings;

  /**
   * @param settings grids and limits
   */
  public StrategySearch(ResearchSettings settings) {
    this.settings = settings;
  }

  /**
   * One instrument's inputs.
   *
   * @param symbol instrument
   * @param bars candles per size
   * @param costs fees and slippage
   * @param rules discipline limits and market hours
   */
  public record SymbolInput(
      String symbol, Map<Timeframe, Bars> bars, CostModel costs, TradingRules rules) {}

  /**
   * What the search returns before storage adds coverage and timing.
   *
   * @param windows training and unseen months per instrument
   * @param tested strategies tried
   * @param candidates the best ones
   */
  public record Outcome(List<SearchWindow> windows, int tested, List<CandidateResult> candidates) {}

  /**
   * Runs the search.
   *
   * @param inputs instruments with their candles
   * @param styles styles to search
   * @param riskPct risk per trade, percent (for the balance figures)
   * @param progress receives short progress lines
   * @return windows, count and the best strategies
   */
  public Outcome run(
      List<SymbolInput> inputs,
      List<TradingStyle> styles,
      double riskPct,
      Consumer<String> progress) {
    List<SearchWindow> windows = new ArrayList<>();
    List<CandidateResult> candidates = new ArrayList<>();
    int tested = 0;
    for (SymbolInput in : inputs) {
      long[] window = window(in, styles);
      if (window == null) {
        progress.accept("Not enough history for " + in.symbol());
        continue;
      }
      long from = window[0];
      long to = window[1];
      long split = to - (to - from) * settings.holdoutPct() / 100;
      windows.add(
          new SearchWindow(
              in.symbol(),
              Instant.ofEpochSecond(from),
              Instant.ofEpochSecond(split),
              Instant.ofEpochSecond(to)));
      for (TradingStyle style : styles) {
        StyleGrid grid = settings.styles().get(style);
        PointGrid points = grid == null ? null : grid.points().get(in.symbol());
        if (points == null) {
          continue;
        }
        progress.accept(
            "Testing %s %s strategies".formatted(in.symbol(), style.name().toLowerCase()));
        List<Scored> kept = new ArrayList<>();
        for (Timeframe tf : grid.resolvedTimeframes()) {
          Bars bars = in.bars().get(tf);
          if (bars == null || bars.size() <= WARM_UP) {
            continue;
          }
          IndicatorCache ind = new IndicatorCache(bars);
          int start = Math.max(WARM_UP, bars.indexAtOrAfter(from - tf.duration().toSeconds()));
          for (SetupFamily family : SetupFamily.values()) {
            List<Scored> familyBest = new ArrayList<>();
            for (Map<String, Integer> params : SetupRules.grid(family)) {
              byte[] signals = SetupRules.signals(family, params, ind);
              for (BigDecimal stop : points.stops()) {
                for (BigDecimal target : points.targets()) {
                  for (double be : BREAK_EVEN_CHOICES) {
                    ExitPlan exit =
                        new ExitPlan(
                            stop.doubleValue(), target.doubleValue(), be, grid.timeStopBars());
                    List<SimulatedTrade> trades =
                        FastSimulator.run(bars, signals, exit, in.costs(), in.rules(), start);
                    tested++;
                    SliceStats training = SliceStats.of(trades, from, split, riskPct);
                    if (training.trades() < settings.minTrainingTrades() || training.avgR() <= 0) {
                      continue;
                    }
                    double score = training.avgR() * Math.sqrt(training.trades());
                    keepBest(
                        familyBest,
                        new Scored(style, tf, family, params, exit, trades, training, score),
                        settings.keepPerFamily());
                  }
                }
              }
            }
            kept.addAll(familyBest);
          }
        }
        List<CandidateResult> styleResults = new ArrayList<>();
        for (Scored s : kept) {
          styleResults.add(judge(in.symbol(), s, from, split, to, riskPct));
        }
        styleResults.sort(
            Comparator.comparing(CandidateResult::verdict)
                .thenComparing(
                    c -> -c.unseen().avgR() * Math.sqrt(Math.max(1, c.unseen().trades()))));
        candidates.addAll(styleResults);
      }
    }
    return new Outcome(windows, tested, candidates);
  }

  /** The common window of an instrument's candle sizes, or {@code null} without enough data. */
  private long[] window(SymbolInput in, List<TradingStyle> styles) {
    long from = Long.MIN_VALUE;
    long to = Long.MIN_VALUE;
    boolean any = false;
    for (TradingStyle style : styles) {
      StyleGrid grid = settings.styles().get(style);
      if (grid == null || !grid.points().containsKey(in.symbol())) {
        continue;
      }
      for (Timeframe tf : grid.resolvedTimeframes()) {
        Bars bars = in.bars().get(tf);
        if (bars == null || bars.size() <= WARM_UP + 10) {
          continue;
        }
        any = true;
        from = Math.max(from, bars.closeTime(WARM_UP - 1));
        to = Math.max(to, bars.closeTime(bars.size() - 1));
      }
    }
    return any && to - from > 30L * 86_400 ? new long[] {from, to} : null;
  }

  /** Adds a strategy to a best-first list of at most {@code limit}. */
  private static void keepBest(List<Scored> best, Scored s, int limit) {
    best.add(s);
    best.sort(Comparator.comparingDouble(Scored::score).reversed());
    if (best.size() > limit) {
      best.removeLast();
    }
  }

  /** Judges a chosen strategy on the unseen months and across quarters. */
  private CandidateResult judge(
      String symbol, Scored s, long from, long split, long to, double riskPct) {
    SliceStats unseen = SliceStats.of(s.trades(), split, to + 1, riskPct);
    SliceStats recent = SliceStats.of(s.trades(), to - RECENT_SECONDS, to + 1, riskPct);
    int quarters = 0;
    int profitable = 0;
    for (long q = from; q < to; q += QUARTER_SECONDS) {
      SliceStats slice =
          SliceStats.of(s.trades(), q, Math.min(q + QUARTER_SECONDS, to + 1), riskPct);
      if (slice.trades() >= 3) {
        quarters++;
        profitable += slice.totalR() > 0 ? 1 : 0;
      }
    }
    Verdict verdict;
    boolean steady = quarters == 0 || profitable * 2 >= quarters;
    if (unseen.trades() >= settings.minHoldoutTrades()
        && unseen.avgR() >= 0.05
        && (unseen.profitFactor() == null || unseen.profitFactor() >= 1.15)
        && steady) {
      verdict = Verdict.HELD_UP;
    } else if (unseen.trades() >= 5 && unseen.avgR() >= 0.03) {
      // A positive but tiny edge (a few hundredths of R) is noise after fees, not a promise.
      verdict = Verdict.PROMISING;
    } else {
      verdict = Verdict.FAILED;
    }
    return new CandidateResult(
        id(symbol, s),
        symbol,
        s.style(),
        s.family(),
        new TreeMap<>(s.params()),
        s.timeframe().code(),
        s.exit().stopPoints(),
        s.exit().targetPoints(),
        s.exit().breakEvenAtR(),
        s.exit().timeStopBars(),
        s.training(),
        unseen,
        recent,
        profitable,
        quarters,
        verdict,
        curve(s.trades(), from));
  }

  /** The running total in R, sampled to about {@value #CURVE_POINTS} points. */
  private static List<CurvePoint> curve(List<SimulatedTrade> trades, long from) {
    List<CurvePoint> points = new ArrayList<>();
    points.add(new CurvePoint(from, 0));
    double total = 0;
    int step = Math.max(1, trades.size() / CURVE_POINTS);
    for (int i = 0; i < trades.size(); i++) {
      SimulatedTrade t = trades.get(i);
      total += t.r();
      if (t.entryTime() >= from && (i % step == 0 || i == trades.size() - 1)) {
        points.add(new CurvePoint(t.exitTime(), Math.round(total * 100) / 100.0));
      }
    }
    return points;
  }

  /**
   * A stable id of a strategy's rules: the first 16 hex digits of SHA-256 over every rule value.
   *
   * @param symbol instrument
   * @param s the strategy
   * @return the id
   */
  static String id(String symbol, Scored s) {
    String canonical =
        String.join(
            "|",
            symbol,
            s.style().name(),
            s.family().name(),
            new TreeMap<>(s.params()).toString(),
            s.timeframe().code(),
            plain(s.exit().stopPoints()),
            plain(s.exit().targetPoints()),
            plain(s.exit().breakEvenAtR()),
            String.valueOf(s.exit().timeStopBars()));
    try {
      byte[] hash =
          MessageDigest.getInstance("SHA-256").digest(canonical.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(hash).substring(0, 16);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 is part of every JDK", e);
    }
  }

  private static String plain(double v) {
    return BigDecimal.valueOf(v).stripTrailingZeros().toPlainString();
  }

  /** A strategy with its trades and training score, while the search runs. */
  record Scored(
      TradingStyle style,
      Timeframe timeframe,
      SetupFamily family,
      Map<String, Integer> params,
      ExitPlan exit,
      List<SimulatedTrade> trades,
      SliceStats training,
      double score) {}
}
