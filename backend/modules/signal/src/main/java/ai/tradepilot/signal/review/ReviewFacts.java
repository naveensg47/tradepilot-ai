package ai.tradepilot.signal.review;

import ai.tradepilot.signal.decision.DecisionRepository.OutcomeCount;
import ai.tradepilot.signal.feedback.CallFeedback;
import ai.tradepilot.signal.feedback.Verdict;
import ai.tradepilot.signal.scorecard.Prediction;
import ai.tradepilot.signal.scorecard.ScoreLine;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Pure text building of the nightly review (ADR-0043): the facts the AI reads, the lessons the code
 * writes when the AI cannot, and the morning report. No I/O, so every line is unit-tested.
 */
final class ReviewFacts {

  private static final DateTimeFormatter DAY =
      DateTimeFormatter.ofPattern("EEE MMM d", Locale.ROOT);
  private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm", Locale.ROOT);

  /** Most single calls listed in the facts. */
  static final int MAX_CALLS_LISTED = 40;

  private ReviewFacts() {}

  /**
   * The facts the AI reviews.
   *
   * @param day the day reviewed
   * @param zone the trader's time zone
   * @param calls the day's calls, newest first
   * @param skips decisions of the day by instrument and result
   * @param earlierLessons the previous review's lessons, so the AI can say whether they held
   * @param traderNotes the trader's thumbs up or down on calls since the day began (ADR-0046)
   * @return plain text
   */
  static String facts(
      LocalDate day,
      ZoneId zone,
      List<Prediction> calls,
      List<OutcomeCount> skips,
      List<String> earlierLessons,
      List<CallFeedback> traderNotes) {
    StringBuilder t = new StringBuilder(2048);
    t.append("Day reviewed: %s (%s time)%n".formatted(DAY.format(day), zone.getId()));
    ScoreLine all = ScoreLine.of("ALL", calls);
    t.append(totals(all)).append('\n');
    Map<String, List<Prediction>> bySymbol = group(calls, Prediction::symbol);
    bySymbol.forEach((symbol, list) -> t.append(totals(ScoreLine.of(symbol, list))).append('\n'));
    List<Prediction> decided = calls.stream().filter(p -> p.result().decided()).toList();
    if (!decided.isEmpty()) {
      t.append("By direction: ").append(split(decided, Prediction::direction)).append('\n');
      t.append("By setup: ").append(split(decided, Prediction::setupType)).append('\n');
    }
    if (!calls.isEmpty()) {
      t.append("Calls (time, instrument, side, setup, conviction, stop and TP1 distance in points,")
          .append(" result, points, best move in points):\n");
      calls.stream()
          .sorted(Comparator.comparing(Prediction::madeAt))
          .limit(MAX_CALLS_LISTED)
          .forEach(p ->
              t.append(
                  "- %s %s %s %s c%d stop %s TP1 %s: %s, %s, best %s%n"
                      .formatted(
                          TIME.format(p.madeAt().atZone(zone)),
                          p.symbol(),
                          p.direction(),
                          p.setupType(),
                          p.conviction(),
                          num(p.riskPoints()),
                          num(p.targetPoints()),
                          p.result().name().toLowerCase(Locale.ROOT),
                          p.points() == null ? "n/a" : signed(p.points()),
                          num(p.bestMovePoints()))));
    }
    if (!skips.isEmpty()) {
      t.append("Market reads by outcome (SIGNAL = a call was made; others = why not):\n");
      skips.forEach(s -> t.append("- %s %s: %d%n".formatted(s.symbol(), s.result(), s.count())));
    }
    if (!traderNotes.isEmpty()) {
      t.append(
          "The trader's own feedback on your reads (weigh it heavily; turn it into lessons):\n");
      traderNotes.stream()
          .limit(MAX_CALLS_LISTED)
          .forEach(f ->
              t.append("- ")
                  .append(
                      f.line(
                          DAY.format(f.readAt().atZone(zone))
                              + " "
                              + TIME.format(f.readAt().atZone(zone))))
                  .append('\n'));
    }
    if (!earlierLessons.isEmpty()) {
      t.append("Lessons you wrote the day before (say if they held):\n");
      earlierLessons.forEach(l -> t.append("- ").append(l).append('\n'));
    }
    return t.toString();
  }

  /**
   * Lessons written by the code when the AI cannot: the plain facts that most deserve attention.
   *
   * @param calls the day's calls
   * @param skips decisions by outcome
   * @param traderNotes the trader's feedback; thumbs-down notes come first
   * @return two to four lessons
   */
  static List<String> codeLessons(
      List<Prediction> calls, List<OutcomeCount> skips, List<CallFeedback> traderNotes) {
    List<String> lessons = new ArrayList<>();
    traderNotes.stream()
        .filter(f -> f.verdict() == Verdict.BAD && f.note() != null && !f.note().isBlank())
        .limit(2)
        .forEach(f -> lessons.add("The trader flagged a " + f.symbol() + " call: " + f.note()));
    List<Prediction> decided = calls.stream().filter(p -> p.result().decided()).toList();
    if (decided.isEmpty()) {
      lessons.add(
          calls.isEmpty()
              ? "No calls were made; check whether good moves were missed."
              : "No call finished yet; judge them when they end.");
    } else {
      group(decided, Prediction::direction)
          .forEach((dir, list) -> lessons.add(groupLesson(dir + " calls", list)));
      group(decided, Prediction::setupType).entrySet().stream()
          .filter(e -> e.getValue().size() >= 2)
          .forEach(e -> lessons.add(groupLesson(e.getKey() + " setups", e.getValue())));
    }
    topSkip(skips)
        .ifPresent(s ->
            lessons.add(
                "Most reads without a trade ended as %s (%d times)."
                    .formatted(s.result(), s.count())));
    return lessons.stream().limit(4).toList();
  }

  /**
   * The morning report.
   *
   * @param day the day reviewed
   * @param calls the day's calls
   * @param summary the AI's summary, or {@code null}
   * @param lessons the lessons
   * @param lessonsByAi whether the AI wrote them
   * @param whyNoAi why the AI did not, or {@code null}
   * @return plain text, a few lines
   */
  static String report(
      LocalDate day,
      List<Prediction> calls,
      String summary,
      List<String> lessons,
      boolean lessonsByAi,
      String whyNoAi) {
    ScoreLine all = ScoreLine.of("ALL", calls);
    StringBuilder t = new StringBuilder(1024);
    t.append("Yesterday (%s): ".formatted(DAY.format(day)));
    if (all.calls() == 0) {
      t.append("no calls.");
    } else {
      t.append(
          "%d call%s, %d won, %d lost, %d missed, net %s points."
              .formatted(
                  all.calls(),
                  all.calls() == 1 ? "" : "s",
                  all.wins(),
                  all.losses(),
                  all.missed(),
                  signed(all.netPoints())));
      if (all.tp1Hits() > 0) {
        t.append(
            " TP1 reached %d time%s, TP2 %d, TP3 %d."
                .formatted(
                    all.tp1Hits(), all.tp1Hits() == 1 ? "" : "s", all.tp2Hits(), all.tp3Hits()));
      }
    }
    t.append('\n');
    if (summary != null && !summary.isBlank()) {
      t.append(summary.strip()).append('\n');
    }
    if (!lessons.isEmpty()) {
      t.append(
          lessonsByAi ? "Lessons for today:\n" : "Notes for today (written without the AI):\n");
      for (int i = 0; i < lessons.size(); i++) {
        t.append(i + 1).append(". ").append(lessons.get(i)).append('\n');
      }
    }
    if (!lessonsByAi && whyNoAi != null) {
      t.append("(").append(whyNoAi).append(")\n");
    }
    return t.toString().strip();
  }

  /** One line of totals. */
  private static String totals(ScoreLine s) {
    return "%s: %d calls, %d won, %d lost, %d missed, %d still open, net %s points, TP1 %d, TP2 %d, TP3 %d"
        .formatted(
            s.symbol(),
            s.calls(),
            s.wins(),
            s.losses(),
            s.missed(),
            s.waitingOrLive(),
            signed(s.netPoints()),
            s.tp1Hits(),
            s.tp2Hits(),
            s.tp3Hits());
  }

  /** "LONG calls: 3 won, 1 lost, +21 points." */
  private static String groupLesson(String label, List<Prediction> list) {
    ScoreLine s = ScoreLine.of(label, list);
    return "%s: %d won, %d lost, %s points."
        .formatted(label, s.wins(), s.losses(), signed(s.netPoints()));
  }

  /** Wins, losses and points per group. */
  private static String split(List<Prediction> calls, Function<Prediction, String> key) {
    return group(calls, key).entrySet().stream()
        .map(e -> {
          ScoreLine s = ScoreLine.of(e.getKey(), e.getValue());
          return "%s %d won %d lost %s"
              .formatted(e.getKey(), s.wins(), s.losses(), signed(s.netPoints()));
        })
        .collect(Collectors.joining("; "));
  }

  /** The most frequent reason a read made no call. */
  private static Optional<OutcomeCount> topSkip(List<OutcomeCount> skips) {
    Map<String, Long> byReason = new TreeMap<>();
    skips.stream()
        .filter(s -> !"SIGNAL".equals(s.result()))
        .forEach(s -> byReason.merge(s.result(), s.count(), Long::sum));
    return byReason.entrySet().stream()
        .max(Map.Entry.comparingByValue())
        .map(e -> new OutcomeCount("ALL", e.getKey(), e.getValue(), null));
  }

  /** Groups calls, keys sorted. */
  private static Map<String, List<Prediction>> group(
      List<Prediction> calls, Function<Prediction, String> key) {
    return calls.stream().collect(Collectors.groupingBy(key, TreeMap::new, Collectors.toList()));
  }

  /** A number with its sign, one decimal. */
  static String signed(BigDecimal value) {
    String text = num(value);
    return value != null && value.signum() > 0 ? "+" + text : text;
  }

  /** A number with one decimal, no trailing zeros; "n/a" for none. */
  private static String num(BigDecimal value) {
    if (value == null) {
      return "n/a";
    }
    return value.setScale(1, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
  }

  /**
   * The trader's journal notes on trades (ADR-0056), as a section of the facts.
   *
   * @param lines one line per note, newest first
   * @return the section, or an empty string when there are no notes
   */
  static String journal(List<String> lines) {
    if (lines.isEmpty()) {
      return "";
    }
    StringBuilder t =
        new StringBuilder(
            "The trader's journal notes on trades (what they saw; weigh it heavily):\n");
    lines.forEach(l -> t.append("- ").append(l).append('\n'));
    return t.toString();
  }

  /**
   * The AI's reviews of the day's closed trades (ADR-0135), as a section of the facts.
   *
   * @param lines one line per trade, newest first
   * @return the section, or an empty string when there are none
   */
  static String closedTrades(List<String> lines) {
    if (lines.isEmpty()) {
      return "";
    }
    StringBuilder t =
        new StringBuilder("Your reviews of the trades that closed that day (UTC times):\n");
    lines.forEach(l -> t.append("- ").append(l).append('\n'));
    return t.toString();
  }

  /**
   * Patterns over the last weeks from the "what if" report (ADR-0058), as a section of the facts.
   *
   * @param findings plain-language findings
   * @return the section, or an empty string when there are none
   */
  static String patterns(List<String> findings) {
    if (findings.isEmpty()) {
      return "";
    }
    StringBuilder t =
        new StringBuilder(
            "Patterns over the last two weeks of calls (replayed by code; turn the strong ones"
                + " into lessons):\n");
    findings.forEach(f -> t.append("- ").append(f).append('\n'));
    return t.toString();
  }
}
