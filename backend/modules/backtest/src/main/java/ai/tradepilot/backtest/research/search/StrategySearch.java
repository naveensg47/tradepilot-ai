package ai.tradepilot.backtest.research.search;

import ai.tradepilot.analysis.regime.MarketRegime;
import ai.tradepilot.analysis.setup.Bars;
import ai.tradepilot.analysis.setup.IndicatorCache;
import ai.tradepilot.analysis.setup.SetupRules;
import ai.tradepilot.backtest.research.engine.CostModel;
import ai.tradepilot.backtest.research.engine.ExitPlan;
import ai.tradepilot.backtest.research.engine.FastSimulator;
import ai.tradepilot.backtest.research.engine.LuckTest;
import ai.tradepilot.backtest.research.engine.Robustness;
import ai.tradepilot.backtest.research.engine.SimulatedTrade;
import ai.tradepilot.backtest.research.engine.SliceStats;
import ai.tradepilot.backtest.research.engine.TradingRules;
import ai.tradepilot.backtest.research.regime.RegimeLabels;
import ai.tradepilot.backtest.research.search.ResearchSettings.PointGrid;
import ai.tradepilot.backtest.research.search.ResearchSettings.StyleGrid;
import ai.tradepilot.backtest.research.search.RobustnessReport.Check;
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
 *
 * <p><b>Training cutoff (R12).</b> A training result counts only trades that also closed by the
 * cutoff, so changing any unseen candle cannot change a training result or the choice.
 *
 * <p><b>Realism and robustness (ADR-0067).</b> Replays pay the spread, fast-market stop slippage
 * and funding, and a target fills only when the price trades through it. A strategy is ranked not
 * by its own best setting but by a blend with its neighbouring stop and target settings (a lone
 * lucky setting ranks low) and by how many consecutive parts of the training months it made money
 * in. A "held up" verdict also needs the unseen months to stay positive with costs made {@code
 * stressFactor} times worse, and a bootstrap of the unseen trades to be confident of the edge.
 *
 * <p><b>Better than luck (ADR-0150).</b> The unseen months play no part in choosing the finalists,
 * but the winners among the finalists are picked on them, so the lucky ones win. So every try of an
 * instrument, over the whole history, also goes into a {@link LuckTest}; "held up" needs a result
 * that the best of all those tries would rarely reach without any skill.
 */
public final class StrategySearch {

  /**
   * Version of the research rules a result was found under (R12), stored with each search so old
   * and new results are not compared as equals. {@code research-v2}: training results count only
   * trades closed by the training cutoff, and the daily loss limit counts the day's net result like
   * the live discipline layer (wins offset losses). Earlier searches (no version) were v1. {@code
   * research-v3}: "held up" also needs a result that beats the luck of all tries (ADR-0150).
   */
  public static final String RULES_VERSION = "research-v3";

  /** Candles skipped at the start so the slowest indicator (EMA 200) has settled. */
  public static final int WARM_UP = 600;

  /** Length of a "quarter" for the consistency count. */
  static final long QUARTER_SECONDS = 91L * 86_400;

  /** Length of the "recent" window. */
  static final long RECENT_SECONDS = 90L * 86_400;

  private static final int CURVE_POINTS = 120;
  private static final double[] BREAK_EVEN_CHOICES = {0, 1.0};

  /** Strategies kept per family before the robustness re-ranking picks the final few. */
  private static final int SHORTLIST_FACTOR = 3;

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
      Map<Timeframe, Replay> replays = new HashMap<>();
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
      Luck luck = new Luck(new LuckTest(from, to), new HashMap<>());
      int firstCandidate = candidates.size();
      int firstPlaybook = playbooks.size();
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
          Replay replay = new Replay(bars, ind.atr(), start, in.costs(), in.rules());
          replays.put(tf, replay);
          Map<Slot, List<Scored>> partPool = new HashMap<>();
          for (SetupFamily family : SetupFamily.values()) {
            Map<Slot, List<Scored>> familyBest = new HashMap<>();
            Map<String, double[][]> plateau = new HashMap<>();
            for (Map<String, Integer> params : SetupRules.grid(family)) {
              byte[] raw = SetupRules.signals(family, params, ind);
              Map<Slot, byte[]> bySlot = new LinkedHashMap<>();
              bySlot.put(Slot.ALL, labels == null ? raw : RegimeLabels.calmOnly(raw, labels));
              if (parts) {
                for (Slot slot : Slot.PARTS) {
                  byte[] masked =
                      RegimeLabels.mask(raw, labels, slot.regime(), slot.withTrendOnly(), (byte) 1);
                  if (count(masked, bars, from, split) >= minPartTrades()) {
                    bySlot.put(slot, masked);
                  }
                }
              }
              int nStops = points.stops().size();
              int nTargets = points.targets().size();
              for (int si = 0; si < nStops; si++) {
                for (int ti = 0; ti < nTargets; ti++) {
                  for (double be : BREAK_EVEN_CHOICES) {
                    ExitPlan exit =
                        new ExitPlan(
                            points.stops().get(si).doubleValue(),
                            points.targets().get(ti).doubleValue(),
                            be,
                            grid.timeStopBars());
                    for (Map.Entry<Slot, byte[]> e : bySlot.entrySet()) {
                      Slot slot = e.getKey();
                      List<SimulatedTrade> trades = replay.run(e.getValue(), exit, in.costs());
                      tested[0]++;
                      luck.test().add(trades);
                      SliceStats training = SliceStats.of(trades, from, split, riskPct, split);
                      int minTrades =
                          slot == Slot.ALL ? settings.minTrainingTrades() : minPartTrades();
                      String key = params + "|" + be + "|" + slot;
                      plateau.computeIfAbsent(key, k -> nanGrid(nStops, nTargets))[si][ti] =
                          training.trades() < minTrades ? Double.NaN : training.avgR();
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
                              e.getValue(),
                              key,
                              si,
                              ti,
                              null,
                              0,
                              0),
                          settings.keepPerFamily() * SHORTLIST_FACTOR);
                    }
                  }
                }
              }
            }
            familyBest.replaceAll(
                (slot, list) -> rerank(list, plateau, span, riskPct, settings.keepPerFamily()));
            kept.addAll(familyBest.getOrDefault(Slot.ALL, List.of()));
            familyBest.forEach((slot, best) -> {
              if (slot != Slot.ALL) {
                partPool.computeIfAbsent(slot, k -> new ArrayList<>()).addAll(best);
              }
            });
          }
          if (parts) {
            PlaybookResult playbook =
                bestPlaybook(in, tf, replay, partPool, span, riskPct, tested, luck);
            if (playbook != null) {
              stylePlaybooks.add(playbook);
            }
          }
        }
        List<CandidateResult> styleResults = new ArrayList<>();
        for (Scored s : kept) {
          styleResults.add(judge(in, s, replays.get(s.timeframe()), span, riskPct, luck));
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
      // Only now is every try of this instrument counted, whatever its style.
      candidates.subList(firstCandidate, candidates.size()).replaceAll(c -> withLuck(c, luck));
      playbooks.subList(firstPlaybook, playbooks.size()).replaceAll(p -> withLuck(p, luck));
    }
    return new Outcome(windows, tested[0], candidates, playbooks);
  }

  /**
   * The comparison with luck of one instrument's search (ADR-0150).
   *
   * @param test has seen every try
   * @param trades trades of the finalists by id, to be compared once every try is counted
   */
  private record Luck(LuckTest test, Map<String, List<SimulatedTrade>> trades) {}

  /** Adds the "better than luck" check to a strategy and lowers its verdict when it fails. */
  private CandidateResult withLuck(CandidateResult c, Luck luck) {
    RobustnessReport report = luckChecked(c.robustness(), luck, c.id());
    return c.withLuck(afterLuck(c.verdict(), report), report);
  }

  /** The same for a playbook and its parts. */
  private PlaybookResult withLuck(PlaybookResult p, Luck luck) {
    RobustnessReport report = luckChecked(p.robustness(), luck, p.id());
    return p.withLuck(
        p.trending() == null ? null : withLuck(p.trending(), luck),
        p.ranging() == null ? null : withLuck(p.ranging(), luck),
        afterLuck(p.verdict(), report),
        report);
  }

  /** A strategy that passed everything else but could be luck is only promising. */
  private static Verdict afterLuck(Verdict before, RobustnessReport report) {
    return before == Verdict.HELD_UP && !report.allPassed() ? Verdict.PROMISING : before;
  }

  /** The checks with the comparison with luck added, in plain words. */
  private RobustnessReport luckChecked(RobustnessReport report, Luck luck, String id) {
    Double pct = luck.test().luckPct(luck.trades().get(id));
    boolean passed = pct != null && pct <= settings.maxLuckPct();
    String detail =
        pct == null
            ? "Too few trades to tell it from luck (needs %d, in %d different half-months)"
                .formatted(LuckTest.MIN_TRADES, LuckTest.MIN_BLOCKS)
            : ("By luck alone, the best of %,d tries would look this good %.0f%% of the time"
                    + " (allowed: %.0f%%)")
                .formatted(luck.test().tried(), pct, settings.maxLuckPct());
    return report.withLuck(
        pct == null ? null : round(pct), new Check(RobustnessReport.BEATS_LUCK, passed, detail));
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
      Replay replay,
      Map<Slot, List<Scored>> pool,
      Span span,
      double riskPct,
      int[] tested,
      Luck luck) {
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

    Bars bars = replay.bars();
    Scored[] best = null;
    ExitPlan[] bestExits = null;
    byte[] bestSignals = null;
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
        List<SimulatedTrade> trades = replay.run(combined, exits, in.costs());
        tested[0]++;
        luck.test().add(trades);
        SliceStats training =
            SliceStats.of(trades, span.from(), span.split(), riskPct, span.split());
        if (training.trades() < settings.minTrainingTrades() || training.avgR() <= 0) {
          continue;
        }
        double score = training.avgR() * Math.sqrt(training.trades());
        if (best == null || score > bestScore) {
          best = new Scored[] {t, r};
          bestExits = exits;
          bestSignals = combined;
          bestTrades = trades;
          bestTraining = training;
          bestScore = score;
        }
      }
    }
    if (best == null) {
      return null;
    }
    CandidateResult trendPart =
        best[0] == null ? null : judge(in, best[0], replay, span, riskPct, luck);
    CandidateResult rangePart =
        best[1] == null ? null : judge(in, best[1], replay, span, riskPct, luck);
    List<SimulatedTrade> stressed =
        replay.run(bestSignals, bestExits, in.costs().stressed(settings.stressFactor()));
    int[] folds = folds(bestTrades, span, riskPct);
    Judged judged = judgeTrades(bestTrades, stressed, span, riskPct, null, folds[0], folds[1]);
    String id = playbookId(in.symbol(), trendPart, rangePart);
    luck.trades().put(id, bestTrades);
    return new PlaybookResult(
        id,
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
        curve(bestTrades, span.from()),
        judged.robustness());
  }

  /** Writes a part's signals into a combined array with its tag. */
  private static void tag(byte[] combined, byte[] signals, byte tag) {
    for (int i = 0; i < signals.length; i++) {
      if (signals[i] != 0) {
        combined[i] = (byte) (signals[i] > 0 ? tag : -tag);
      }
    }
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

  /**
   * The common window of an instrument's candle sizes, or {@code null} without enough data. It
   * starts where the earliest candle size has warmed up (ADR-0067): a long candle size needs weeks
   * more history before its indicators settle, and waiting for it would throw those weeks away for
   * every short candle size too. A long candle size simply starts trading later in the window.
   */
  private long[] window(SymbolInput in, List<TradingStyle> styles) {
    long from = Long.MAX_VALUE;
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
        from = Math.min(from, bars.closeTime(WARM_UP - 1));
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
   * @param robustness the checks behind the verdict (ADR-0067)
   */
  private record Judged(
      SliceStats unseen,
      SliceStats recent,
      int profitableQuarters,
      int quarters,
      Verdict verdict,
      RobustnessReport robustness) {}

  /**
   * Judges trades on the unseen months, across quarters and with the ADR-0067 checks.
   *
   * @param trades the replay's trades
   * @param stressed the same strategy replayed with costs made {@code stressFactor} times worse
   * @param span training and unseen months
   * @param riskPct risk per trade, percent
   * @param neighbourAvgR mean training result of the neighbouring settings, or {@code null}
   * @param profitableFolds training parts that made money
   * @param folds training parts with enough trades
   * @return results, verdict and checks
   */
  private Judged judgeTrades(
      List<SimulatedTrade> trades,
      List<SimulatedTrade> stressed,
      Span span,
      double riskPct,
      Double neighbourAvgR,
      int profitableFolds,
      int folds) {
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
    boolean steady = quarters == 0 || profitable * 2 >= quarters;
    SliceStats stressedUnseen = SliceStats.of(stressed, split, to + 1, riskPct);
    double[] unseenR = Robustness.results(trades, split, to + 1);
    Robustness.Edge edge = Robustness.edge(unseenR);
    double worstDrawdown = Robustness.worstLikelyDrawdown(Robustness.results(trades, from, to + 1));
    double avgCost = Robustness.meanCost(trades, split, to + 1);

    List<Check> checks = new ArrayList<>();
    checks.add(
        new Check(
            "ENOUGH_TRADES",
            unseen.trades() >= settings.minHoldoutTrades(),
            "%d trades on the unseen months (needs %d)"
                .formatted(unseen.trades(), settings.minHoldoutTrades())));
    checks.add(
        new Check(
            "UNSEEN_PROFIT",
            unseen.avgR() >= 0.05
                && (unseen.profitFactor() == null || unseen.profitFactor() >= 1.15),
            "Made %+.2fR a trade on months it never saw, after costs of %.2fR a trade"
                .formatted(unseen.avgR(), avgCost)));
    checks.add(
        new Check(
            "STEADY_QUARTERS",
            steady,
            "%d of %d quarters ended in profit".formatted(profitable, quarters)));
    checks.add(
        new Check(
            "STEADY_TRAINING",
            folds == 0 || profitableFolds * 2 > folds,
            "Made money in %d of %d parts of the months it was chosen on"
                .formatted(profitableFolds, folds)));
    if (neighbourAvgR != null) {
      checks.add(
          new Check(
              "NOT_A_LUCKY_SETTING",
              neighbourAvgR > 0,
              "Nearby stop and target settings made %+.2fR a trade too".formatted(neighbourAvgR)));
    }
    checks.add(
        new Check(
            "SURVIVES_HIGHER_COSTS",
            stressedUnseen.trades() > 0 && stressedUnseen.avgR() > 0,
            "With costs %.1f times higher it still made %+.2fR a trade on unseen months"
                .formatted(settings.stressFactor(), stressedUnseen.avgR())));
    checks.add(
        new Check(
            "CONFIDENT_EDGE",
            edge.confidencePct() >= settings.minEdgeConfidencePct(),
            "%.0f%% of reshuffled samples of its unseen trades made money (needs %.0f%%)"
                .formatted(edge.confidencePct(), settings.minEdgeConfidencePct())));
    RobustnessReport robustness =
        new RobustnessReport(
            profitableFolds,
            folds,
            neighbourAvgR == null ? null : round(neighbourAvgR),
            settings.stressFactor(),
            round(stressedUnseen.avgR()),
            round(edge.confidencePct()),
            round(edge.lowAvgR()),
            round(worstDrawdown),
            round(avgCost),
            null,
            checks);

    Verdict verdict;
    if (robustness.allPassed()) {
      verdict = Verdict.HELD_UP;
    } else if (unseen.trades() >= 5 && unseen.avgR() >= 0.03 && stressedUnseen.avgR() > 0) {
      // A positive but tiny edge (a few hundredths of R), or one that higher costs erase, is noise
      // after fees, not a promise.
      verdict = Verdict.PROMISING;
    } else {
      verdict = Verdict.FAILED;
    }
    return new Judged(unseen, recent, profitable, quarters, verdict, robustness);
  }

  /**
   * Profitable and counted parts of the training months: the training span cut into {@code
   * trainingFolds} consecutive parts; a part counts with at least three trades.
   *
   * @return {profitable, counted}
   */
  private int[] folds(List<SimulatedTrade> trades, Span span, double riskPct) {
    int k = settings.trainingFolds();
    long length = (span.split() - span.from()) / k;
    int counted = 0;
    int profitable = 0;
    for (int f = 0; f < k; f++) {
      long a = span.from() + f * length;
      long b = f == k - 1 ? span.split() : a + length;
      SliceStats slice = SliceStats.of(trades, a, b, riskPct, span.split());
      if (slice.trades() >= 3) {
        counted++;
        profitable += slice.totalR() > 0 ? 1 : 0;
      }
    }
    return new int[] {profitable, counted};
  }

  /**
   * Re-ranks a shortlist by robustness and keeps the best {@code limit}: the training result per
   * trade is blended half and half with the mean of the neighbouring stop and target settings (a
   * neighbour without enough trades counts as zero), and the score is scaled by the share of
   * training parts that made money.
   */
  private List<Scored> rerank(
      List<Scored> shortlist,
      Map<String, double[][]> plateau,
      Span span,
      double riskPct,
      int limit) {
    List<Scored> out = new ArrayList<>();
    for (Scored s : shortlist) {
      Double neighbours = neighbourMean(plateau.get(s.gridKey()), s.stopIndex(), s.targetIndex());
      int[] folds = folds(s.trades(), span, riskPct);
      double own = s.training().avgR();
      double blended = neighbours == null ? own : (own + neighbours) / 2;
      double foldShare = folds[1] == 0 ? 1 : (double) folds[0] / folds[1];
      double score = blended * Math.sqrt(s.training().trades()) * foldShare;
      if (score > 0) {
        out.add(s.ranked(score, neighbours, folds[0], folds[1]));
      }
    }
    out.sort(Comparator.comparingDouble(Scored::score).reversed());
    return out.size() > limit ? new ArrayList<>(out.subList(0, limit)) : out;
  }

  /** Mean of the up-to-four grid neighbours; missing results count as zero. */
  static Double neighbourMean(double[][] grid, int si, int ti) {
    if (grid == null) {
      return null;
    }
    double sum = 0;
    int n = 0;
    int[][] steps = {{-1, 0}, {1, 0}, {0, -1}, {0, 1}};
    for (int[] d : steps) {
      int a = si + d[0];
      int b = ti + d[1];
      if (a < 0 || b < 0 || a >= grid.length || b >= grid[a].length) {
        continue;
      }
      double v = grid[a][b];
      sum += Double.isNaN(v) ? 0 : v;
      n++;
    }
    return n == 0 ? null : sum / n;
  }

  /** A stops-by-targets grid with no results yet. */
  private static double[][] nanGrid(int stops, int targets) {
    double[][] g = new double[stops][targets];
    for (double[] row : g) {
      java.util.Arrays.fill(row, Double.NaN);
    }
    return g;
  }

  /** Judges a chosen strategy on the unseen months, across quarters and with the checks. */
  private CandidateResult judge(
      SymbolInput in, Scored s, Replay replay, Span span, double riskPct, Luck luck) {
    List<SimulatedTrade> stressed =
        replay.run(
            s.signals(), new ExitPlan[] {s.exit()}, in.costs().stressed(settings.stressFactor()));
    int[] folds =
        s.folds() > 0
            ? new int[] {s.profitableFolds(), s.folds()}
            : folds(s.trades(), span, riskPct);
    Judged j =
        judgeTrades(s.trades(), stressed, span, riskPct, s.neighbourAvgR(), folds[0], folds[1]);
    String id = id(in.symbol(), s);
    luck.trades().put(id, s.trades());
    return new CandidateResult(
        id,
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
        byRegime(s.trades(), in.bars().get(s.timeframe()), in.regimes().get(s.timeframe())),
        j.robustness());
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

  /**
   * A strategy with its trades and training score, while the search runs.
   *
   * @param gridKey its parameters, break-even rule and slot: the stop and target grid it belongs to
   * @param stopIndex position of its stop in that grid
   * @param targetIndex position of its target in that grid
   * @param neighbourAvgR mean training result of its grid neighbours, once re-ranked
   * @param profitableFolds training parts that made money, once re-ranked
   * @param folds training parts with enough trades, once re-ranked (0 before)
   */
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
      byte[] signals,
      String gridKey,
      int stopIndex,
      int targetIndex,
      Double neighbourAvgR,
      int profitableFolds,
      int folds) {

    /** The same strategy with its robustness score. */
    Scored ranked(double newScore, Double neighbours, int profitable, int counted) {
      return new Scored(
          style,
          timeframe,
          family,
          params,
          exit,
          trades,
          training,
          newScore,
          slot,
          signals,
          gridKey,
          stopIndex,
          targetIndex,
          neighbours,
          profitable,
          counted);
    }
  }

  /**
   * What every replay of one instrument and candle size shares.
   *
   * @param bars the candles
   * @param atr average true range per candle, for fast-market stop slippage
   * @param start first candle index whose signal may trade
   * @param baseCosts the instrument's costs (kept for reference)
   * @param rules discipline limits and market hours
   */
  record Replay(Bars bars, double[] atr, int start, CostModel baseCosts, TradingRules rules) {

    /** Replays one strategy. */
    List<SimulatedTrade> run(byte[] signals, ExitPlan exit, CostModel costs) {
      return run(signals, new ExitPlan[] {exit}, costs);
    }

    /** Replays strategies sharing one account. */
    List<SimulatedTrade> run(byte[] signals, ExitPlan[] exits, CostModel costs) {
      return FastSimulator.run(bars, signals, exits, costs, rules, start, atr);
    }
  }
}
