package ai.tradepilot.signal.whatif;

import ai.tradepilot.signal.scorecard.CallResult;
import ai.tradepilot.signal.scorecard.Prediction;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.function.ToDoubleFunction;

/**
 * Replays finished calls under other rules and turns the clear differences into findings
 * (ADR-0058). Pure: no database, no clock, so every number can be checked by a unit test.
 *
 * <p>Results are in R: the call's result in points divided by its planned risk (entry to stop). The
 * tracker's result already includes partial exits at Target 1 and the break-even stop, so "every
 * call" is what following every call with the autopilot's own exits would have made.
 *
 * <p>The two exit rules are <b>estimates</b> from the highest target the price reached: "everything
 * at Target 1" banks the whole call at Target 1 when it was reached; "everything at Target 2" banks
 * it at Target 2 when reached and counts 0 R when only Target 1 was reached (the stop sits at the
 * entry by then). A call that never reached Target 1 keeps its real result under both.
 */
public final class WhatIfCalculator {

  /** A difference in average result smaller than this is noise, not a finding. */
  static final BigDecimal MEANINGFUL_R = new BigDecimal("0.15");

  /** Most findings reported. */
  static final int MAX_FINDINGS = 5;

  private static final int SCALE = 2;

  private WhatIfCalculator() {}

  /** A trading session, by the call's UTC hour, labelled in India time. */
  enum Session {
    ASIA("Asia hours (05:30-12:30 IST)", 0, 7),
    LONDON("London hours (12:30-17:30 IST)", 7, 12),
    NEW_YORK("New York hours (17:30-01:30 IST)", 12, 20),
    LATE("Late night (01:30-05:30 IST)", 20, 24);

    final String label;
    final int fromHourUtc;
    final int toHourUtc;

    Session(String label, int fromHourUtc, int toHourUtc) {
      this.label = label;
      this.fromHourUtc = fromHourUtc;
      this.toHourUtc = toHourUtc;
    }

    /** The session a call was made in. */
    static Session of(Instant at) {
      int hour = at.atOffset(ZoneOffset.UTC).getHour();
      for (Session s : values()) {
        if (hour >= s.fromHourUtc && hour < s.toHourUtc) {
          return s;
        }
      }
      return LATE;
    }
  }

  /**
   * Builds the report.
   *
   * @param calls the period's calls, any order, any state
   * @param taken decision ids the autopilot traded
   * @param minCalls fewest finished calls a group needs before a finding is drawn
   * @param since start of the period
   * @param days length of the period
   * @return the report
   */
  public static WhatIfReport compute(
      List<Prediction> calls, Set<Long> taken, int minCalls, Instant since, int days) {
    List<Prediction> done =
        calls.stream()
            .filter(WhatIfCalculator::finished)
            .sorted(Comparator.comparing(Prediction::madeAt))
            .toList();
    int open =
        (int)
            calls.stream()
                .filter(p -> p.result() == CallResult.WAITING || p.result() == CallResult.LIVE)
                .count();
    int missed = (int) calls.stream().filter(p -> p.result() == CallResult.MISSED).count();

    List<Scenario> scenarios = new ArrayList<>();
    Scenario every = scenario("every", "Every call", "overall", done, WhatIfCalculator::actualR);
    scenarios.add(every);
    Scenario traded =
        scenario(
            "traded",
            "Only what the autopilot traded",
            "overall",
            filter(done, p -> taken.contains(p.decisionId())),
            WhatIfCalculator::actualR);
    Scenario skipped =
        scenario(
            "skipped",
            "Only calls it did not trade",
            "overall",
            filter(done, p -> !taken.contains(p.decisionId())),
            WhatIfCalculator::actualR);
    scenarios.add(traded);
    scenarios.add(skipped);
    Scenario high =
        scenario(
            "conviction-high",
            "Conviction 4-5 only",
            "conviction",
            filter(done, p -> p.conviction() >= 4),
            WhatIfCalculator::actualR);
    Scenario low =
        scenario(
            "conviction-low",
            "Conviction 1-3 only",
            "conviction",
            filter(done, p -> p.conviction() <= 3),
            WhatIfCalculator::actualR);
    scenarios.add(high);
    scenarios.add(low);
    List<Scenario> symbols =
        grouped(done, Prediction::symbol, s -> s + " only", "symbol-", "instrument");
    scenarios.addAll(symbols);
    List<Scenario> sides =
        grouped(done, Prediction::direction, WhatIfCalculator::sideLabel, "side-", "side");
    scenarios.addAll(sides);
    List<Scenario> sessions = new ArrayList<>();
    for (Session s : Session.values()) {
      List<Prediction> in = filter(done, p -> Session.of(p.madeAt()) == s);
      if (!in.isEmpty()) {
        sessions.add(
            scenario(
                "session-" + s.name().toLowerCase(java.util.Locale.ROOT),
                s.label,
                "session",
                in,
                WhatIfCalculator::actualR));
      }
    }
    scenarios.addAll(sessions);
    Scenario tp1 =
        estimate("exit-tp1", "Exit everything at Target 1", done, WhatIfCalculator::allAtTarget1);
    Scenario tp2 =
        estimate("exit-tp2", "Exit everything at Target 2", done, WhatIfCalculator::allAtTarget2);
    scenarios.add(tp1);
    scenarios.add(tp2);

    List<String> findings = new ArrayList<>();
    if (done.size() < minCalls) {
      findings.add(
          "Only %d finished call(s) in %d day(s): too few to tell which rules work (need %d)."
              .formatted(done.size(), days, minCalls));
    } else {
      compare(high, low, minCalls).ifPresent(findings::add);
      compare(traded, skipped, minCalls)
          .map(f ->
              better(skipped, traded)
                  ? f + " The entry filters may be turning down good calls."
                  : f + " The filters are keeping the weaker calls out.")
          .ifPresent(findings::add);
      bestVersusWorst(sessions, minCalls).ifPresent(findings::add);
      bestVersusWorst(symbols, minCalls).ifPresent(findings::add);
      bestVersusWorst(sides, minCalls).ifPresent(findings::add);
      exitFinding(every, tp1).ifPresent(findings::add);
      exitFinding(every, tp2).ifPresent(findings::add);
      if (findings.isEmpty()) {
        findings.add(
            "No rule did clearly better than following every call (all within %s R a call)."
                .formatted(MEANINGFUL_R.toPlainString()));
      }
    }
    return new WhatIfReport(
        since,
        days,
        done.size(),
        open,
        missed,
        minCalls,
        scenarios,
        findings.stream().limit(MAX_FINDINGS).toList());
  }

  /** A call that ended with a result in points and a usable risk. */
  static boolean finished(Prediction p) {
    boolean ended =
        p.result() == CallResult.WIN
            || p.result() == CallResult.LOSS
            || p.result() == CallResult.FLAT;
    return ended && p.points() != null && p.riskPoints() != null && p.riskPoints().signum() > 0;
  }

  /** The call's real result in R. */
  static double actualR(Prediction p) {
    return p.points().doubleValue() / p.riskPoints().doubleValue();
  }

  /** Estimated R had the whole call been closed at Target 1 once reached. */
  static double allAtTarget1(Prediction p) {
    if (p.bestTarget() >= 1 && p.targetPoints() != null) {
      return p.targetPoints().doubleValue() / p.riskPoints().doubleValue();
    }
    return actualR(p);
  }

  /** Estimated R had the whole call waited for Target 2, stop at the entry after Target 1. */
  static double allAtTarget2(Prediction p) {
    if (p.bestTarget() >= 2 && p.target2() != null) {
      return p.target2().subtract(p.entry()).abs().doubleValue() / p.riskPoints().doubleValue();
    }
    if (p.bestTarget() == 1) {
      return 0;
    }
    return actualR(p);
  }

  /** A real-result scenario per value of a key, in key order. */
  private static List<Scenario> grouped(
      List<Prediction> done,
      Function<Prediction, String> key,
      Function<String, String> label,
      String keyPrefix,
      String group) {
    Map<String, List<Prediction>> by = new TreeMap<>();
    done.forEach(p -> by.computeIfAbsent(key.apply(p), k -> new ArrayList<>()).add(p));
    List<Scenario> out = new ArrayList<>();
    by.forEach((value, list) ->
        out.add(
            scenario(
                keyPrefix + value.toLowerCase(java.util.Locale.ROOT),
                label.apply(value),
                group,
                list,
                WhatIfCalculator::actualR)));
    return out;
  }

  /** Plain words for LONG and SHORT. */
  private static String sideLabel(String direction) {
    return "LONG".equals(direction) ? "Buys (long) only" : "Sells (short) only";
  }

  /** An exit-rule scenario over every finished call. */
  private static Scenario estimate(
      String key, String label, List<Prediction> done, ToDoubleFunction<Prediction> r) {
    Scenario s = scenario(key, label, "exit", done, r);
    return new Scenario(
        s.key(),
        s.label(),
        s.group(),
        s.calls(),
        s.wins(),
        s.losses(),
        s.winRatePct(),
        s.totalR(),
        s.averageR(),
        s.maxDrawdownR(),
        true);
  }

  /** Adds up calls (already in time order) under one way of scoring them. */
  static Scenario scenario(
      String key,
      String label,
      String group,
      List<Prediction> calls,
      ToDoubleFunction<Prediction> r) {
    int wins = 0;
    int losses = 0;
    double total = 0;
    double peak = 0;
    double drawdown = 0;
    for (Prediction p : calls) {
      double value = r.applyAsDouble(p);
      if (value > 0) {
        wins++;
      } else if (value < 0) {
        losses++;
      }
      total += value;
      peak = Math.max(peak, total);
      drawdown = Math.max(drawdown, peak - total);
    }
    BigDecimal rate =
        wins + losses == 0
            ? null
            : BigDecimal.valueOf(100.0 * wins / (wins + losses)).setScale(1, RoundingMode.HALF_UP);
    return new Scenario(
        key,
        label,
        group,
        calls.size(),
        wins,
        losses,
        rate,
        r(total),
        calls.isEmpty() ? null : r(total / calls.size()),
        r(drawdown),
        false);
  }

  /** A finding when two groups both have enough calls and differ meaningfully. */
  private static Optional<String> compare(Scenario a, Scenario b, int minCalls) {
    if (a.calls() < minCalls || b.calls() < minCalls) {
      return Optional.empty();
    }
    BigDecimal gap = a.averageR().subtract(b.averageR()).abs();
    if (gap.compareTo(MEANINGFUL_R) < 0) {
      return Optional.empty();
    }
    Scenario good = better(a, b) ? a : b;
    Scenario bad = good == a ? b : a;
    return Optional.of(
        "%s averaged %s R a call over %d calls, against %s R for %s (%d calls)."
            .formatted(
                good.label(),
                signed(good.averageR()),
                good.calls(),
                signed(bad.averageR()),
                lowerFirst(bad.label()),
                bad.calls()));
  }

  /** The best and worst of a group, when both have enough calls and differ meaningfully. */
  private static Optional<String> bestVersusWorst(List<Scenario> group, int minCalls) {
    List<Scenario> enough = group.stream().filter(s -> s.calls() >= minCalls).toList();
    if (enough.size() < 2) {
      return Optional.empty();
    }
    Scenario best = enough.stream().max(Comparator.comparing(Scenario::averageR)).orElseThrow();
    Scenario worst = enough.stream().min(Comparator.comparing(Scenario::averageR)).orElseThrow();
    return compare(best, worst, minCalls);
  }

  /** A finding when an exit rule beats the autopilot's own exits by a meaningful margin. */
  private static Optional<String> exitFinding(Scenario actual, Scenario exitRule) {
    if (actual.averageR() == null || exitRule.averageR() == null) {
      return Optional.empty();
    }
    BigDecimal gap = exitRule.averageR().subtract(actual.averageR());
    if (gap.compareTo(MEANINGFUL_R) < 0) {
      return Optional.empty();
    }
    return Optional.of(
        "%s would have made about %s R a call instead of %s R (estimate from how far price went)."
            .formatted(exitRule.label(), signed(exitRule.averageR()), signed(actual.averageR())));
  }

  /** Whether {@code a} has the higher average result. */
  private static boolean better(Scenario a, Scenario b) {
    return a.averageR().compareTo(b.averageR()) >= 0;
  }

  /** Only finished calls that match. */
  private static List<Prediction> filter(List<Prediction> calls, Predicate<Prediction> keep) {
    return calls.stream().filter(keep).toList();
  }

  /** Rounds to two decimals. */
  private static BigDecimal r(double value) {
    return BigDecimal.valueOf(value).setScale(SCALE, RoundingMode.HALF_UP);
  }

  /** A number with its sign, for example +0.45 or -0.20. */
  static String signed(BigDecimal value) {
    return (value.signum() > 0 ? "+" : "") + value.toPlainString();
  }

  /** "Conviction 1-3 only" becomes "conviction 1-3 only" mid-sentence; "BTCUSD only" stays. */
  private static String lowerFirst(String text) {
    if (text.length() < 2 || !Character.isLowerCase(text.charAt(1))) {
      return text;
    }
    return Character.toLowerCase(text.charAt(0)) + text.substring(1);
  }
}
