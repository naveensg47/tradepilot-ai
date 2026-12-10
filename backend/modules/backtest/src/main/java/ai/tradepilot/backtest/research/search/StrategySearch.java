package ai.tradepilot.backtest.research.search;

import ai.tradepilot.analysis.regime.MarketRegime;
import ai.tradepilot.analysis.setup.Bars;
import ai.tradepilot.analysis.setup.IndicatorCache;
import ai.tradepilot.analysis.setup.SetupRules;
import ai.tradepilot.backtest.research.engine.CostModel;
import ai.tradepilot.backtest.research.engine.ExitPlan;
import ai.tradepilot.backtest.research.engine.FastSimulator;
import ai.tradepilot.backtest.research.engine.SimulatedTrade;
import ai.tradepilot.backtest.research.engine.SliceStats;
import ai.tradepilot.backtest.research.engine.TradingRules;
import ai.tradepilot.backtest.research.regime.RegimeLabels;
import ai.tradepilot.backtest.research.search.ResearchSettings.PointGrid;
import ai.tradepilot.backtest.research.search.ResearchSettings.StyleGrid;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.strategy.PlaybookRegime;
import ai.tradepilot.common.strategy.SetupFamily;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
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
 *
 * <p><b>Regime playbooks (ADR-0032).</b> When the input carries regime labels, signals in choppy
 * (chaotic) markets are dropped, because the live autopilot never trades then. The same grid is
 * also replayed with signals kept only in trending markets (with and without "only with the trend")
 * and only in sideways markets. The best few of each kind per candle size are combined into
 * playbooks, replayed together as one account, and the combination with the best training result is
 * judged on the unseen months like any strategy.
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

  /** Signal strength tag of a playbook's trending part in a combined replay. */
  private static final byte TRENDING_TAG = 1;

  /** Signal strength tag of a playbook's sideways part in a combined replay. */
  private static final byte RANGING_TAG = 2;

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
   * @param regimes regime codes per candle ({@link RegimeLabels}) per size; a size without labels
   *     is searched without regime rules and gets no playbooks
   */
  public record SymbolInput(
      String symbol,
      Map<Timeframe, Bars> bars,
      CostModel costs,
      TradingRules rules,
      Map<Timeframe, byte[]> regimes) {

    /** Copies the maps; a missing regime map means no labels. */
    public SymbolInput {
      regimes = regimes == null ? Map.of() : Map.copyOf(regimes);
    }

    /**
     * Input without regime labels.
     *
     * @param symbol instrument
     * @param bars candles per size
     * @param costs fees and slippage
     * @param rules discipline limits and market hours
     */
    public SymbolInput(
        String symbol, Map<Timeframe, Bars> bars, CostModel costs, TradingRules rules) {
      this(symbol, bars, costs, rules, Map.of());
    }
  }

  /**
   * What the search returns before storage adds coverage and timing.
   *
   * @param windows training and unseen months per instrument
   * @param tested strategies tried
   * @param candidates the best ones
   * @param playbooks the best regime playbook per instrument, style and candle size
   */
  public record Outcome(
      List<SearchWindow> windows,
      int tested,
      List<CandidateResult> candidates,
      List<PlaybookResult> playbooks) {}

  /**
   * Which signals a replay keeps (ADR-0032).
   *
   * @param regime market kind, or {@code null} for every calm market
   * @param withTrendOnly in trending markets keep only signals in the trend's direction
   */
  record Slot(PlaybookRegime regime, boolean withTrendOnly) {

    static final Slot ALL = new Slot(null, false);
    static final Slot TRENDING = new Slot(PlaybookRegime.TRENDING, false);
    static final Slot WITH_TREND = new Slot(PlaybookRegime.TRENDING, true);
    static final Slot RANGING = new Slot(PlaybookRegime.RANGING, false);
    static final List<Slot> PARTS = List.of(TRENDING, WITH_TREND, RANGING);
  }

  /**
   * Runs the search.
   *
   * @param inputs instruments with their candles
   * @param styles styles to search
   * @param riskPct risk per trade, percent (for the balance figures)
   * @param progress receives short progress lines
   * @return windows, count, the best strategies and the best playbooks
   */
  public Outcome run(
      List<SymbolInput> inputs,
      List<TradingStyle> styles,
      double riskPct,
      Consumer<String> progress) {
    List<SearchWindow> windows = new ArrayList<>();
    List<CandidateResult> candidates = new ArrayList<>();
    List<PlaybookResult> playbooks = new ArrayList<>();
    int[] tested = {0};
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
      Span span = new Span(from, split, to);
      for (TradingStyle style : styles) {
        StyleGrid grid = settings.styles().get(style);
        PointGrid points = grid == null ? null : grid.points().get(in.symbol());
        if (points == null) {
          continue;
        }
        progress.accept(
            "Testing %s %s strategies".formatted(in.symbol(), style.name().toLowerCase()));
        List<Scored> kept = new ArrayList<>();
        List<PlaybookResult> stylePlaybooks = new ArrayList<>();
        for (Timeframe tf : grid.resolvedTimeframes()) {
          Bars bars = in.bars().get(tf);
          if (bars == null || bars.size() <= WARM_UP) {
            continue;
          }
          byte[] labels = in.regimes().get(tf);
          if (labels != null && labels.length != bars.size()) {
            throw new IllegalArgumentException("One regime label per candle is required");
          }
          boolean parts = labels != null && settings.playbookParts() > 0;
          IndicatorCache ind = new IndicatorCache(bars);
          int start = Math.max(WARM_UP, bars.indexAtOrAfter(from - tf.duration().toSeconds()));
          Map<Slot, List<Scored>> partPool = new HashMap<>();
          for (SetupFamily family : SetupFamily.values()) {
            Map<Slot, List<Scored>> familyBest = new HashMap<>();
            for (Map<String, Integer> params : SetupRules.grid(family)) {
              byte[] raw = SetupRules.signals(family, params, ind);
              Map<Slot, byte[]> bySlot = new LinkedHashMap<>();
              bySlot.put(Slot.ALL, labels == null ? raw : calmOnly(raw, labels));
              if (parts) {
                for (Slot slot : Slot.PARTS) {
                  byte[] masked =
                      RegimeLabels.mask(raw, labels, slot.regime(), slot.withTrendOnly(), (byte) 1);
                  if (count(masked, bars, from, split) >= minPartTrades()) {
                    bySlot.put(slot, masked);
                  }
                }
              }
              for (BigDecimal stop : points.stops()) {
                for (BigDecimal target : points.targets()) {
                  for (double be : BREAK_EVEN_CHOICES) {
                    ExitPlan exit =
                        new ExitPlan(
                            stop.doubleValue(), target.doubleValue(), be, grid.timeStopBars());
                    for (Map.Entry<Slot, byte[]> e : bySlot.entrySet()) {
                      Slot slot = e.getKey();
                      List<SimulatedTrade> trades =
                          FastSimulator.run(
                              bars, e.getValue(), exit, in.costs(), in.rules(), start);
                      tested[0]++;
                      SliceStats training = SliceStats.of(trades, from, split, riskPct);
                      int minTrades =
                          slot == Slot.ALL ? settings.minTrainingTrades() : minPartTrades();
                      if (training.trades() < minTrades || training.avgR() <= 0) {
                        continue;
                      }
                      double score = training.avgR() * Math.sqrt(training.trades());
                      keepBest(
                          familyBest.computeIfAbsent(slot, k -> new ArrayList<>()),
                          new Scored(
                              style,
                              tf,
                              family,
                              params,
                              exit,
                              trades,
                              training,
                              score,
                              slot,
                              e.getValue()),
                          settings.keepPerFamily());
                    }
                  }
                }
              }
            }
            kept.addAll(familyBest.getOrDefault(Slot.ALL, List.of()));
            familyBest.forEach((slot, best) -> {
              if (slot != Slot.ALL) {
                partPool.computeIfAbsent(slot, k -> new ArrayList<>()).addAll(best);
              }
            });
          }
          if (parts) {
            PlaybookResult playbook =
                bestPlaybook(in, tf, bars, labels, start, partPool, span, riskPct, tested);
            if (playbook != null) {
              stylePlaybooks.add(playbook);
            }
          }
        }
        List<CandidateResult> styleResults = new ArrayList<>();
        for (Scored s : kept) {
          styleResults.add(judge(in, s, span, riskPct));
        }
        styleResults.sort(
            Comparator.comparing(CandidateResult::verdict)
                .thenComparing(
                    c -> -c.unseen().avgR() * Math.sqrt(Math.max(1, c.unseen().trades()))));
        candidates.addAll(styleResults);
        stylePlaybooks.sort(
            Comparator.comparing(PlaybookResult::verdict)
                .thenComparing(
                    p -> -p.unseen().avgR() * Math.sqrt(Math.max(1, p.unseen().trades()))));
        playbooks.addAll(stylePlaybooks);
      }
    }
    return new Outcome(windows, tested[0], candidates, playbooks);
  }

  /** Training, split and end of one instrument's history, epoch seconds. */
  private record Span(long from, long split, long to) {}

  /** Fewest training trades for one part of a playbook: it trades in only some markets. */
  private int minPartTrades() {
    return Math.max(5, settings.minTrainingTrades() / 2);
  }

  /**
   * Builds the best playbook of one candle size: the best few trending and sideways parts by
   * training score, every combination (a part may be missing) replayed together as one account, and
   * the combination with the best training score judged on the unseen months.
   *
   * @return the playbook, or {@code null} when no combination made money on the training months
   */
  private PlaybookResult bestPlaybook(
      SymbolInput in,
      Timeframe tf,
      Bars bars,
      byte[] labels,
      int start,
      Map<Slot, List<Scored>> pool,
      Span span,
      double riskPct,
      int[] tested) {
    List<Scored> trending = new ArrayList<>();
    pool.forEach((slot, list) -> {
      if (slot.regime() == PlaybookRegime.TRENDING) {
        trending.addAll(list);
      }
    });
    List<Scored> ranging = new ArrayList<>(pool.getOrDefault(Slot.RANGING, List.of()));
    trending.sort(Comparator.comparingDouble(Scored::score).reversed());
    ranging.sort(Comparator.comparingDouble(Scored::score).reversed());
    List<Scored> trendChoices = new ArrayList<>();
    trendChoices.add(null);
    trendChoices.addAll(trending.subList(0, Math.min(settings.playbookParts(), trending.size())));
    List<Scored> rangeChoices = new ArrayList<>();
    rangeChoices.add(null);
    rangeChoices.addAll(ranging.subList(0, Math.min(settings.playbookParts(), ranging.size())));

    Scored[] best = null;
    List<SimulatedTrade> bestTrades = null;
    SliceStats bestTraining = null;
    double bestScore = 0;
    for (Scored t : trendChoices) {
      for (Scored r : rangeChoices) {
        if (t == null && r == null) {
          continue;
        }
        byte[] combined = new byte[bars.size()];
        if (t != null) {
          tag(combined, t.signals(), TRENDING_TAG);
        }
        if (r != null) {
          tag(combined, r.signals(), RANGING_TAG);
        }
        // A missing part's slot still needs a plan in the array; no signal ever selects it.
        ExitPlan[] exits = {t != null ? t.exit() : r.exit(), r != null ? r.exit() : t.exit()};
        List<SimulatedTrade> trades =
            FastSimulator.run(bars, combined, exits, in.costs(), in.rules(), start);
        tested[0]++;
        SliceStats training = SliceStats.of(trades, span.from(), span.split(), riskPct);
        if (training.trades() < settings.minTrainingTrades() || training.avgR() <= 0) {
          continue;
        }
        double score = training.avgR() * Math.sqrt(training.trades());
        if (best == null || score > bestScore) {
          best = new Scored[] {t, r};
          bestTrades = trades;
          bestTraining = training;
          bestScore = score;
        }
      }
    }
    if (best == null) {
      return null;
    }
    CandidateResult trendPart = best[0] == null ? null : judge(in, best[0], span, riskPct);
    CandidateResult rangePart = best[1] == null ? null : judge(in, best[1], span, riskPct);
    Judged judged = judgeTrades(bestTrades, span, riskPct);
    return new PlaybookResult(
        playbookId(in.symbol(), trendPart, rangePart),
        in.symbol(),
        (best[0] != null ? best[0] : best[1]).style(),
        tf.code(),
        trendPart,
        rangePart,
        bestTraining,
        judged.unseen(),
        judged.recent(),
        judged.profitableQuarters(),
        judged.quarters(),
        judged.verdict(),
        curve(bestTrades, span.from()));
  }

  /** Writes a part's signals into a combined array with its tag. */
  private static void tag(byte[] combined, byte[] signals, byte tag) {
    for (int i = 0; i < signals.length; i++) {
      if (signals[i] != 0) {
        combined[i] = (byte) (signals[i] > 0 ? tag : -tag);
      }
    }
  }

  /** Drops signals in choppy markets, which the live autopilot never trades (ADR-0015). */
  private static byte[] calmOnly(byte[] signals, byte[] labels) {
    byte[] out = new byte[signals.length];
    for (int i = 0; i < signals.length; i++) {
      MarketRegime regime = RegimeLabels.regime(labels[i]);
      out[i] = regime == MarketRegime.CHAOTIC ? 0 : signals[i];
    }
    return out;
  }

  /** Signals on candles closing in {@code [from, to)}: an upper bound on the trades there. */
  private static int count(byte[] signals, Bars bars, long from, long to) {
    int n = 0;
    for (int i = 0; i < signals.length; i++) {
      if (signals[i] != 0 && bars.closeTime(i) >= from && bars.closeTime(i) < to) {
        n++;
      }
    }
    return n;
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

  /**
   * Unseen-months results, consistency and verdict of a list of trades.
   *
   * @param unseen results on the unseen months
   * @param recent results on the last 90 days
   * @param profitableQuarters quarters that ended positive
   * @param quarters quarters with at least three trades
   * @param verdict how it held up
   */
  private record Judged(
      SliceStats unseen,
      SliceStats recent,
      int profitableQuarters,
      int quarters,
      Verdict verdict) {}

  /** Judges trades on the unseen months and across quarters. */
  private Judged judgeTrades(List<SimulatedTrade> trades, Span span, double riskPct) {
    long from = span.from();
    long split = span.split();
    long to = span.to();
    SliceStats unseen = SliceStats.of(trades, split, to + 1, riskPct);
    SliceStats recent = SliceStats.of(trades, to - RECENT_SECONDS, to + 1, riskPct);
    int quarters = 0;
    int profitable = 0;
    for (long q = from; q < to; q += QUARTER_SECONDS) {
      SliceStats slice = SliceStats.of(trades, q, Math.min(q + QUARTER_SECONDS, to + 1), riskPct);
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
    return new Judged(unseen, recent, profitable, quarters, verdict);
  }

  /** Judges a chosen strategy on the unseen months and across quarters. */
  private CandidateResult judge(SymbolInput in, Scored s, Span span, double riskPct) {
    Judged j = judgeTrades(s.trades(), span, riskPct);
    return new CandidateResult(
        id(in.symbol(), s),
        in.symbol(),
        s.style(),
        s.family(),
        new TreeMap<>(s.params()),
        s.timeframe().code(),
        s.exit().stopPoints(),
        s.exit().targetPoints(),
        s.exit().breakEvenAtR(),
        s.exit().timeStopBars(),
        s.training(),
        j.unseen(),
        j.recent(),
        j.profitableQuarters(),
        j.quarters(),
        j.verdict(),
        curve(s.trades(), span.from()),
        s.slot().regime(),
        s.slot().withTrendOnly(),
        byRegime(s.trades(), in.bars().get(s.timeframe()), in.regimes().get(s.timeframe())));
  }

  /**
   * Splits trades by the market kind at their signal candle (the candle before the entry).
   *
   * @return one split per market kind with trades or none when there are no labels
   */
  static List<RegimeSplit> byRegime(List<SimulatedTrade> trades, Bars bars, byte[] labels) {
    if (labels == null || bars == null) {
      return List.of();
    }
    Map<String, double[]> sums = new LinkedHashMap<>();
    for (String market : List.of("TRENDING", "RANGING", "CHAOTIC")) {
      sums.put(market, new double[3]);
    }
    for (SimulatedTrade t : trades) {
      int signal = bars.indexAtOrAfter(t.entryTime()) - 1;
      if (signal < 0 || signal >= labels.length) {
        continue;
      }
      MarketRegime regime = RegimeLabels.regime(labels[signal]);
      if (regime == null) {
        continue;
      }
      String market = regime.isTrending() ? "TRENDING" : regime.name();
      double[] sum = sums.get(market);
      sum[0]++;
      sum[1] += t.r();
      sum[2] += t.r() > 0 ? 1 : 0;
    }
    List<RegimeSplit> out = new ArrayList<>();
    sums.forEach((market, sum) -> {
      int n = (int) sum[0];
      if (n > 0) {
        out.add(
            new RegimeSplit(
                market, n, round(sum[1]), round(sum[1] / n), round(100.0 * sum[2] / n)));
      }
    });
    return out;
  }

  private static double round(double v) {
    return Math.round(v * 100) / 100.0;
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
   * A stable id of a strategy's rules: the first 16 hex digits of SHA-256 over every rule value. A
   * playbook part also hashes its market kind and trend rule, so it never shares an id with the
   * same rules trading in every market.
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
    if (s.slot().regime() != null) {
      canonical += "|" + s.slot().regime().name() + "|" + s.slot().withTrendOnly();
    }
    return sha16(canonical);
  }

  /** A stable id of a playbook: its instrument and its parts' ids. */
  static String playbookId(String symbol, CandidateResult trending, CandidateResult ranging) {
    return sha16(
        String.join(
            "|",
            "playbook",
            symbol,
            trending == null ? "-" : trending.id(),
            ranging == null ? "-" : ranging.id()));
  }

  private static String sha16(String canonical) {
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
      double score,
      Slot slot,
      byte[] signals) {}
}
