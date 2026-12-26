package ai.tradepilot.backtest.aitest;

import ai.tradepilot.analysis.pasttest.InstructionVersion;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.ToDoubleFunction;

/**
 * What all scored answers of a model say together (ADR-0137): each version of the instructions
 * against chance, and each other version against the live one on the same moments. Pure logic.
 *
 * <p>Careful on purpose. A result counts as proven only when it lies {@value #SURE} standard errors
 * from chance (about 1 in 100 by luck). That is stricter than the usual 2, because several versions
 * and two measures are looked at, and again after every test.
 *
 * @param versions one result per version, the live one first
 * @param comparisons every other version against the live one
 */
public record Scoreboard(List<VersionResult> versions, List<Comparison> comparisons, Veto veto) {

  /** Standard errors a result must lie from chance to count as proven. */
  static final double SURE = 2.6;

  /** Added to {@link #SURE} for the edge a sample finds four times in five. */
  private static final double POWER = 0.84;

  /** Fewest forecasts before anything is said about them. */
  static final int MIN_FORECASTS = 50;

  /** Fewest reads with trades before anything is said about them. */
  static final int MIN_TRADE_READS = 30;

  /** Fewest signals agreed with, and turned down, before anything is said about the veto. */
  static final int MIN_SIGNALS = 20;

  /** Never null. */
  public Scoreboard {
    versions = List.copyOf(versions);
    comparisons = List.copyOf(comparisons);
  }

  /** What a sample says. */
  public enum Verdict {
    /** Proven better. */
    BETTER,
    /** Proven worse. */
    WORSE,
    /** Enough answers for a first look, but the difference may be luck. */
    NOT_PROVEN,
    /** Too few answers to say anything. */
    TOO_FEW
  }

  /**
   * One scored answer.
   *
   * @param moment market and time, the same text for every version asked about it
   * @param version tag of the instructions
   * @param score what became of it
   */
  public record Scored(String moment, String version, ReadScore score) {}

  /**
   * How often the up-or-down forecasts were right.
   *
   * @param count forecasts that leaned to one side
   * @param rightPct share that was right
   * @param chancePct share luck would give, from how often the AI said "up" and the price rose
   * @param marginPct the real share lies within this many points of {@code rightPct}, almost surely
   * @param provablePct smallest lead over chance this many forecasts would show
   * @param verdict what it says
   */
  public record Forecasts(
      int count,
      double rightPct,
      double chancePct,
      double marginPct,
      double provablePct,
      Verdict verdict) {}

  /**
   * How the planned trades did.
   *
   * @param reads reads that led to at least one trade
   * @param trades all trades
   * @param wonPct share that reached the first target
   * @param chanceWonPct the same for random entries of the same size
   * @param averageR average result after costs, in multiples of the risk
   * @param edgeR how much better than the random entries, per trade
   * @param marginR the real edge lies within this of {@code edgeR}, almost surely
   * @param verdict what the edge says
   */
  public record Trades(
      int reads,
      int trades,
      double wonPct,
      double chanceWonPct,
      double averageR,
      double edgeR,
      double marginR,
      Verdict verdict) {}

  /**
   * One version's result.
   *
   * @param tag the version
   * @param name its name
   * @param live whether the autopilot trades with it
   * @param answers scored answers
   * @param forecasts the forecasts
   * @param trades the trades
   */
  public record VersionResult(
      String tag, String name, boolean live, int answers, Forecasts forecasts, Trades trades) {}

  /**
   * A version against the live one, on the moments both were asked about.
   *
   * @param tag the other version
   * @param name its name
   * @param moments moments both gave a forecast for
   * @param rightLeadPct how many points more often it was right
   * @param marginPct the real lead lies within this, almost surely
   * @param verdict what it says
   */
  public record Comparison(
      String tag,
      String name,
      int moments,
      double rightLeadPct,
      double marginPct,
      Verdict verdict) {}

  /**
   * Whether the AI's veto on strategies' signals helps (ADR-0142).
   *
   * @param agreed signals it agreed with
   * @param rejected signals it turned down
   * @param agreedR average result of the first, in multiples of the risk
   * @param rejectedR average result of the second, had they been taken
   * @param allR average result of all
   * @param leadR how much better the agreed ones did
   * @param marginR the real lead lies within this of {@code leadR}, almost surely
   * @param verdict {@code BETTER} when the veto picks the better trades
   */
  public record Veto(
      int agreed,
      int rejected,
      double agreedR,
      double rejectedR,
      double allR,
      double leadR,
      double marginR,
      Verdict verdict) {}

  /**
   * Works out the scoreboard.
   *
   * @param versions the versions, the live one first
   * @param scored all scored answers
   * @param signals the verdicts on strategies' signals
   * @return the scoreboard; versions without answers are listed with zeros
   */
  static Scoreboard of(
      List<InstructionVersion> versions, List<Scored> scored, List<SignalScore> signals) {
    List<VersionResult> results = new ArrayList<>();
    List<Comparison> comparisons = new ArrayList<>();
    InstructionVersion live =
        versions.stream().filter(InstructionVersion::live).findFirst().orElse(null);
    for (InstructionVersion v : versions) {
      List<ReadScore> own = scoresOf(scored, v);
      results.add(
          new VersionResult(v.tag(), v.name(), v.live(), own.size(), forecasts(own), trades(own)));
      if (live != null && !v.live()) {
        comparisons.add(compare(v, live, scored));
      }
    }
    return new Scoreboard(results, comparisons, veto(signals));
  }

  /** Signals the AI agreed with against those it turned down. */
  private static Veto veto(List<SignalScore> signals) {
    List<SignalScore> yes = signals.stream().filter(SignalScore::agreed).toList();
    List<SignalScore> no = signals.stream().filter(s -> !s.agreed()).toList();
    Mean agreed = Mean.of(yes, SignalScore::resultR);
    Mean rejected = Mean.of(no, SignalScore::resultR);
    double lead = yes.isEmpty() || no.isEmpty() ? 0 : agreed.mean() - rejected.mean();
    double error = Math.hypot(agreed.error(), rejected.error());
    return new Veto(
        yes.size(),
        no.size(),
        agreed.mean(),
        rejected.mean(),
        Mean.of(signals, SignalScore::resultR).mean(),
        lead,
        SURE * error,
        verdict(lead, error, Math.min(yes.size(), no.size()), MIN_SIGNALS));
  }

  /**
   * The smallest lead over a coin flip a number of forecasts shows four times in five.
   *
   * @param forecasts how many
   * @return percentage points
   */
  static double provablePct(int forecasts) {
    return forecasts < 1 ? 50 : Math.min(50, (SURE + POWER) * 50 / Math.sqrt(forecasts));
  }

  private static List<ReadScore> scoresOf(List<Scored> scored, InstructionVersion v) {
    return scored.stream().filter(s -> s.version().equals(v.tag())).map(Scored::score).toList();
  }

  /** Right or wrong against what luck would give. */
  private static Forecasts forecasts(List<ReadScore> scores) {
    List<ReadScore> all = scores.stream().filter(ReadScore::hasForecast).toList();
    int n = all.size();
    if (n == 0) {
      return new Forecasts(0, 0, 50, 0, provablePct(0), Verdict.TOO_FEW);
    }
    double said = all.stream().filter(ReadScore::saidHigher).count() / (double) n;
    double went = all.stream().filter(ReadScore::wentHigher).count() / (double) n;
    // Saying "up" all the time in a rising market is no skill, so luck is not always 50%.
    double luck = said * went + (1 - said) * (1 - went);
    Mean right = Mean.of(all, s -> s.saidHigher() == s.wentHigher() ? 1 : 0);
    // The error is taken at luck: a small perfect sample would otherwise have none at all.
    double error = Math.sqrt(Math.max(luck * (1 - luck), 0.0475) / n);
    return new Forecasts(
        n,
        right.mean() * 100,
        luck * 100,
        SURE * error * 100,
        provablePct(n),
        verdict(right.mean() - luck, error, n, MIN_FORECASTS));
  }

  /** Trades against random entries; the unit is the read, because its trades share one idea. */
  private static Trades trades(List<ReadScore> scores) {
    List<ReadScore> all = scores.stream().filter(s -> !s.trades().isEmpty()).toList();
    List<TradeScore> trades = all.stream().flatMap(s -> s.trades().stream()).toList();
    if (all.isEmpty()) {
      return new Trades(0, 0, 0, 0, 0, 0, 0, Verdict.TOO_FEW);
    }
    Mean edge = Mean.of(all, ReadScore::edgeR);
    return new Trades(
        all.size(),
        trades.size(),
        trades.stream().filter(TradeScore::won).count() * 100.0 / trades.size(),
        trades.stream().mapToDouble(TradeScore::chanceWon).average().orElse(0) * 100,
        all.stream().mapToDouble(ReadScore::averageR).average().orElse(0),
        edge.mean(),
        SURE * edge.error(),
        verdict(edge.mean(), edge.error(), all.size(), MIN_TRADE_READS));
  }

  /** Two versions on the same moments; only where both leaned to a side. */
  private static Comparison compare(
      InstructionVersion v, InstructionVersion live, List<Scored> scored) {
    Map<String, ReadScore> base =
        scored.stream()
            .filter(s -> s.version().equals(live.tag()) && s.score().hasForecast())
            .collect(java.util.stream.Collectors.toMap(Scored::moment, Scored::score, (a, b) -> a));
    List<Integer> leads =
        scored.stream()
            .filter(s -> s.version().equals(v.tag()) && s.score().hasForecast())
            .filter(s -> base.containsKey(s.moment()))
            .map(s -> right(s.score()) - right(base.get(s.moment())))
            .toList();
    if (leads.isEmpty()) {
      return new Comparison(v.tag(), v.name(), 0, 0, 0, Verdict.TOO_FEW);
    }
    Mean lead = Mean.of(leads, i -> i);
    return new Comparison(
        v.tag(),
        v.name(),
        leads.size(),
        lead.mean() * 100,
        SURE * lead.error() * 100,
        verdict(lead.mean(), lead.error(), leads.size(), MIN_FORECASTS));
  }

  private static int right(ReadScore s) {
    return s.saidHigher() == s.wentHigher() ? 1 : 0;
  }

  /** Better or worse only when luck is a very unlikely reason. */
  private static Verdict verdict(double lead, double error, int count, int least) {
    if (count < least) {
      return Verdict.TOO_FEW;
    }
    if (Math.abs(lead) <= SURE * error) {
      return Verdict.NOT_PROVEN;
    }
    return lead > 0 ? Verdict.BETTER : Verdict.WORSE;
  }

  /**
   * An average and its standard error.
   *
   * @param mean the average
   * @param error the standard error; 0 for fewer than two values
   */
  private record Mean(double mean, double error) {

    /** The average of one number per item. */
    static <T> Mean of(List<T> items, ToDoubleFunction<T> value) {
      double mean = items.stream().mapToDouble(value).average().orElse(0);
      int n = items.size();
      if (n < 2) {
        return new Mean(mean, 0);
      }
      double squares =
          items.stream().mapToDouble(i -> Math.pow(value.applyAsDouble(i) - mean, 2)).sum();
      return new Mean(mean, Math.sqrt(squares / (n - 1) / n));
    }
  }
}
