package ai.tradepilot.common.strategy;

import java.util.Arrays;
import java.util.List;
import java.util.SplittableRandom;

/**
 * Asks how good the best of many tries would look if none of them had any skill (ADR-0150).
 *
 * <p>A search that replays thousands of combinations always finds some with a fine history, also in
 * prices without any pattern. This test sees <b>every</b> combination the search tried, not only
 * the ones it kept. It cuts the history into half-month blocks and builds worlds without skill by
 * turning the result of whole blocks around at random: two weeks of +3R become -3R as often as not.
 * The same blocks turn for every combination, so strategies that win and lose together stay
 * together, and a thousand near copies do not count as a thousand separate tries. In each world the
 * strongest combination is noted. A strategy beats luck when few of those worlds hold anything as
 * strong.
 *
 * <p>Strength is the total result divided by how much the blocks scatter around the average trade,
 * so one lucky stretch does not look strong. Whole blocks are turned, not single trades, because
 * trades close together share the same market. Blocks of 15 days found a planted edge more often
 * than blocks of 30 days, above all on a short history.
 *
 * <p>Give it the tries one by one with {@link #add}; nothing is stored per try. Random draws use a
 * fixed seed, so the same tries always give the same answer. Not safe for use by several threads.
 */
public final class LuckTest {

  /** Fewest different blocks with trades: with fewer, no result can be told from luck. */
  public static final int MIN_BLOCKS = 8;

  /** Fewest trades over the whole history for a try to count. */
  public static final int MIN_TRADES = 30;

  /** Worlds without skill. */
  static final int WORLDS = 1000;

  /** Days of one block unless told otherwise. */
  private static final int BLOCK_DAYS = 15;

  private static final long SEED = 0x51C4_0150L;

  /** Keeps a strategy whose blocks all came out alike from dividing by zero. */
  private static final double TINY = 1e-6;

  private final long from;
  private final long to;
  private final long blockSeconds;
  private final int blocks;

  /** {@code +1} or {@code -1} per world and block. */
  private final byte[][] turns;

  /** The strongest try of each world so far. */
  private final double[] best = new double[WORLDS];

  private int tried;

  /**
   * @param from start of the history, epoch seconds
   * @param to end of the history, epoch seconds
   */
  public LuckTest(long from, long to) {
    this(from, to, BLOCK_DAYS);
  }

  /**
   * A test with blocks of another length, for trades that end within days on a short history
   * (ADR-0201).
   *
   * @param from start of the history, epoch seconds
   * @param to end of the history, epoch seconds
   * @param blockDays days of one block; much longer than a trade, or its luck is split in two
   */
  public LuckTest(long from, long to, int blockDays) {
    if (to <= from) {
      throw new IllegalArgumentException("The history must end after it starts");
    }
    this.from = from;
    this.to = to;
    this.blockSeconds = blockDays * 86_400L;
    this.blocks = (int) ((to - from) / blockSeconds) + 1;
    this.turns = new byte[WORLDS][blocks];
    SplittableRandom random = new SplittableRandom(SEED);
    for (byte[] world : turns) {
      for (int b = 0; b < blocks; b++) {
        world[b] = (byte) (random.nextBoolean() ? 1 : -1);
      }
    }
    Arrays.fill(best, Double.NEGATIVE_INFINITY);
  }

  /**
   * Counts one try. Call it for every combination, also the losing ones.
   *
   * @param trades its trades over the whole history
   */
  public void add(List<? extends TimedResult> trades) {
    tried++;
    Blocks b = blocks(trades);
    if (!b.enough()) {
      return;
    }
    for (int w = 0; w < WORLDS; w++) {
      best[w] = Math.max(best[w], b.strength(turns[w]));
    }
  }

  /**
   * How often luck alone would do as well as these trades. Call it after every try was added.
   *
   * @param trades one strategy's trades over the whole history
   * @return the share of worlds without skill whose best try is at least as strong, 0-100; {@code
   *     null} when the strategy traded too little to tell
   */
  public Double luckPct(List<? extends TimedResult> trades) {
    Blocks b = blocks(trades);
    if (!b.enough()) {
      return null;
    }
    double strength = b.strength(null);
    int asGood = 1; // The real history counts as one world, so the answer is never exactly zero.
    for (double v : best) {
      asGood += v >= strength ? 1 : 0;
    }
    return 100.0 * asGood / (WORLDS + 1);
  }

  /**
   * Tries counted so far.
   *
   * @return tries
   */
  public int tried() {
    return tried;
  }

  /** Sums trades per block, counted back from the end so the newest block is a full one. */
  private Blocks blocks(List<? extends TimedResult> trades) {
    double[] n = new double[blocks];
    double[] sum = new double[blocks];
    for (TimedResult t : trades) {
      if (t.entryTime() >= from && t.entryTime() <= to) {
        int b = (int) ((to - t.entryTime()) / blockSeconds);
        n[b]++;
        sum[b] += t.r();
      }
    }
    return new Blocks(n, sum);
  }

  /**
   * One try's trades and total result per block.
   *
   * @param n trades per block
   * @param sum total R per block
   */
  private record Blocks(double[] n, double[] sum) {

    /** Whether it traded enough, in enough different blocks. */
    boolean enough() {
      return Arrays.stream(n).sum() >= MIN_TRADES
          && Arrays.stream(n).filter(v -> v > 0).count() >= MIN_BLOCKS;
    }

    /**
     * Total result over its scatter: the average trade's distance from zero, in standard errors.
     *
     * @param turn which blocks are turned around, or {@code null} for the real history
     */
    double strength(byte[] turn) {
      double trades = 0;
      double total = 0;
      for (int b = 0; b < n.length; b++) {
        trades += n[b];
        total += turn == null ? sum[b] : turn[b] * sum[b];
      }
      double mean = total / trades;
      double scatter = 0;
      for (int b = 0; b < n.length; b++) {
        double miss = (turn == null ? sum[b] : turn[b] * sum[b]) - mean * n[b];
        scatter += miss * miss;
      }
      return total / Math.sqrt(Math.max(scatter, TINY));
    }
  }
}
