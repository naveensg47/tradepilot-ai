package ai.tradepilot.signal.whatif;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/** Writes the "what if" report as a short plain-text message for Telegram. */
public final class WhatIfText {

  private WhatIfText() {}

  /**
   * The message.
   *
   * @param report the report
   * @param names instrument names to show instead of symbols (for example XAUTUSD to Gold)
   * @return plain text, well under Telegram's limit
   */
  public static String message(WhatIfReport report, Map<String, String> names) {
    StringBuilder t = new StringBuilder(1024);
    t.append("🔁 What if: the AI's calls of the last ")
        .append(report.days())
        .append(report.days() == 1 ? " day" : " days")
        .append('\n');
    t.append(
        "%d finished, %d still open, %d never reached the entry. Results in R (1 R = the planned risk).%n%n"
            .formatted(report.finishedCalls(), report.openCalls(), report.missedCalls()));
    List<Scenario> shown =
        report.scenarios().stream()
            .filter(s -> s.calls() > 0)
            .filter(s -> !s.group().equals("session") && !s.group().equals("side"))
            .toList();
    for (Scenario s : shown) {
      t.append("• ")
          .append(rename(s.label(), names))
          .append(s.estimate() ? " (estimate)" : "")
          .append(": ")
          .append(line(s))
          .append('\n');
    }
    t.append('\n');
    if (report.findings().isEmpty()) {
      t.append("Nothing stands out yet.");
    } else {
      t.append("What stands out:\n");
      t.append(
          report.findings().stream()
              .map(f -> "– " + rename(f, names))
              .collect(Collectors.joining("\n")));
    }
    t.append("\n\nProposals only: nothing changes by itself. Full table: Reports › What if.");
    return t.toString();
  }

  /** "12 calls, 58% won, +3.40 R (+0.28 a call)". */
  private static String line(Scenario s) {
    String rate =
        s.winRatePct() == null
            ? ""
            : ", " + s.winRatePct().stripTrailingZeros().toPlainString() + "% won";
    BigDecimal avg = s.averageR() == null ? BigDecimal.ZERO : s.averageR();
    return "%d call%s%s, %s R (%s a call)"
        .formatted(
            s.calls(),
            s.calls() == 1 ? "" : "s",
            rate,
            WhatIfCalculator.signed(s.totalR()),
            WhatIfCalculator.signed(avg));
  }

  /** Replaces symbols with their friendly names. */
  private static String rename(String text, Map<String, String> names) {
    String out = text;
    for (Map.Entry<String, String> e : names.entrySet()) {
      out = out.replace(e.getKey(), e.getValue());
    }
    return out;
  }
}
