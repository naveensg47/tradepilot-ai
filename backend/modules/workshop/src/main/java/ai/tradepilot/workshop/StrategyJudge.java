package ai.tradepilot.workshop;

import ai.tradepilot.common.strategy.LuckTest;
import ai.tradepilot.workshop.Finding.Check;
import ai.tradepilot.workshop.Finding.Point;
import ai.tradepilot.workshop.StrategyAccount.Try;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Picks and judges strategies, as pure functions of their trades (ADR-0201). The same honesty rules
 * as the Bitcoin and gold search (ADR-0030, ADR-0150): chosen on the older prices only, judged on
 * the newer ones, and compared with the luck of every try.
 */
final class StrategyJudge {

  /** Newest share of the prices that plays no part in choosing, in percent. */
  static final int UNSEEN_PCT = 30;

  /** Fewest trades on the older prices to be picked. */
  static final int MIN_OLDER_TRADES = 20;

  /** Fewest trades on the newer prices to pass. */
  static final int MIN_UNSEEN_TRADES = 15;

  /** Luck may look this good at most this often, in percent. */
  static final double MAX_LUCK_PCT = 5;

  /** Days of a block in the comparison with luck: trades here end within a week. */
  static final int BLOCK_DAYS = 7;

  /** Most strategies kept per market and trade type. */
  static final int KEPT = 5;

  private static final int PARTS = 6;
  private static final int CURVE_POINTS = 120;

  /** Extra costs of the harder test, as a share of the normal ones. */
  private static final double EXTRA_COST = 0.5;

  private final LuckTest luck;
  private final Map<String, Picked> best = new LinkedHashMap<>();

  /** A try that leads its kind, with its score on the older prices. */
  private record Picked(Try played, Slice older, double score) {}

  /**
   * @param from start of the longest price history
   * @param to end of the prices
   */
  StrategyJudge(Instant from, Instant to) {
    this.luck = new LuckTest(from.getEpochSecond(), to.getEpochSecond(), BLOCK_DAYS);
  }

  /** Counts a try and keeps it when it leads its market, trade type and kind so far. */
  void add(Try played) {
    luck.add(played.trades());
    Instant split = split(played);
    // A trade still open at the split would let newer prices choose.
    Slice older =
        Slice.of(played.trades().stream().filter(t -> !t.closedAt().isAfter(split)).toList());
    if (older.trades() < MIN_OLDER_TRADES || older.average() <= 0) {
      return;
    }
    double score = strength(played.trades(), split, older);
    StrategyCard card = played.card();
    best.merge(
        card.market() + "|" + card.type() + "|" + card.kind(),
        new Picked(played, older, score),
        (a, b) -> b.score() > a.score() ? b : a);
  }

  /**
   * Average result over its scatter on the older prices: steady ones first, lone lucky hits last.
   */
  private static double strength(List<PlayedTrade> trades, Instant split, Slice older) {
    double scatter = 0;
    for (PlayedTrade t : trades) {
      if (!t.closedAt().isAfter(split)) {
        scatter += Math.pow(t.r() - older.average(), 2);
      }
    }
    return older.total() / Math.sqrt(Math.max(scatter, 1e-9));
  }

  /** Judges the picked ones. Call it after every try was added. */
  List<Finding> findings() {
    Map<String, Integer> kept = new HashMap<>();
    List<Finding> out = new ArrayList<>();
    best.values().stream()
        .sorted(Comparator.comparingDouble(Picked::score).reversed())
        .filter(p -> {
          StrategyCard card = p.played().card();
          return kept.merge(card.market() + card.type(), 1, Integer::sum) <= KEPT;
        })
        .forEach(p -> out.add(judge(p)));
    out.sort(
        Comparator.comparing((Finding f) -> f.card().market())
            .thenComparing(f -> f.card().type())
            .thenComparing(Finding::verdict)
            .thenComparing(f -> f.luckPct() == null ? 101 : f.luckPct())
            .thenComparing(f -> -f.unseen().average()));
    return List.copyOf(out);
  }

  /** Strategies tried. */
  int tried() {
    return luck.tried();
  }

  /** Runs the checks on one strategy. */
  private Finding judge(Picked picked) {
    Try played = picked.played();
    Instant split = split(played);
    List<PlayedTrade> trades = played.trades();
    List<PlayedTrade> newer = trades.stream().filter(t -> !t.openedAt().isBefore(split)).toList();
    Slice unseen = Slice.of(newer);
    double harder =
        newer.stream().mapToDouble(t -> t.r() - EXTRA_COST * t.cost()).average().orElse(0);
    int[] parts = goodParts(played);
    Double luckPct = luck.luckPct(trades);
    List<Check> checks = new ArrayList<>();
    checks.add(
        new Check(
            "ENOUGH_TRADES",
            unseen.trades() >= MIN_UNSEEN_TRADES,
            "%d trades on the newer prices (needs %d)"
                .formatted(unseen.trades(), MIN_UNSEEN_TRADES)));
    checks.add(
        new Check(
            "UNSEEN_PROFIT",
            unseen.average() > 0,
            "Made %+.1f%% of the money at risk per trade on prices it was not chosen on"
                .formatted(100 * unseen.average())));
    checks.add(
        new Check(
            "STEADY_PARTS",
            parts[0] * 2 > parts[1],
            "Made money in %d of %d parts of the whole time".formatted(parts[0], parts[1])));
    checks.add(
        new Check(
            "SURVIVES_HIGHER_COSTS",
            harder > 0,
            "With costs half as high again it made %+.1f%% per trade".formatted(100 * harder)));
    checks.add(
        new Check(
            "BEATS_LUCK",
            luckPct != null && luckPct <= MAX_LUCK_PCT,
            luckPct == null
                ? "Too few trades to tell it from luck (needs %d, in %d different weeks)"
                    .formatted(LuckTest.MIN_TRADES, LuckTest.MIN_BLOCKS)
                : "By luck alone, the best of %,d tries would look this good %.0f%% of the time (allowed: %.0f%%)"
                    .formatted(luck.tried(), luckPct, MAX_LUCK_PCT)));
    Verdict verdict =
        checks.stream().allMatch(Check::passed)
            ? Verdict.HELD_UP
            : unseen.average() > 0 && harder > 0 ? Verdict.PROMISING : Verdict.FAILED;
    return new Finding(
        played.card(),
        verdict,
        played.from(),
        split,
        played.to(),
        picked.older(),
        unseen,
        luckPct,
        checks,
        curve(trades));
  }

  /** Parts of the whole time that made money, and parts with at least three trades. */
  private static int[] goodParts(Try played) {
    long from = played.from().getEpochSecond();
    double length = (played.to().getEpochSecond() - from) / (double) PARTS;
    int[] count = new int[PARTS];
    double[] sum = new double[PARTS];
    for (PlayedTrade t : played.trades()) {
      int part = Math.clamp((int) ((t.entryTime() - from) / length), 0, PARTS - 1);
      count[part]++;
      sum[part] += t.r();
    }
    int good = 0;
    int counted = 0;
    for (int i = 0; i < PARTS; i++) {
      if (count[i] >= 3) {
        counted++;
        good += sum[i] > 0 ? 1 : 0;
      }
    }
    return new int[] {good, counted};
  }

  /** The moment that parts the older prices from the newer ones. */
  private static Instant split(Try played) {
    Duration all = Duration.between(played.from(), played.to());
    return played.to().minus(all.multipliedBy(UNSEEN_PCT).dividedBy(100));
  }

  /** The running sum, thinned out for drawing. */
  static List<Point> curve(List<PlayedTrade> trades) {
    List<Point> points = new ArrayList<>();
    double total = 0;
    int step = Math.max(1, trades.size() / CURVE_POINTS);
    for (int i = 0; i < trades.size(); i++) {
      total += trades.get(i).r();
      if (i % step == 0 || i == trades.size() - 1) {
        points.add(
            new Point(
                trades.get(i).closedAt().getEpochSecond(), Math.round(total * 1000) / 1000.0));
      }
    }
    return points;
  }
}
