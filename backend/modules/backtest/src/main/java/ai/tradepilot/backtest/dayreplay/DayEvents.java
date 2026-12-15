package ai.tradepilot.backtest.dayreplay;

import ai.tradepilot.common.domain.Direction;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns a day's plans, trades and target hits into one timeline in plain words (ADR-0066). Pure, so
 * it is tested without a database. Only moments inside the window are kept; a plan armed the day
 * before still shows on the chart, but its arming is not a moment of this day.
 */
final class DayEvents {

  /** The trade manager's target note, for example "Target 1 (2658) reached at 2658.4.". */
  private static final Pattern TARGET =
      Pattern.compile("^Target ([12]) \\(([^)]+)\\) reached at ([^\\s]+?)\\.?$");

  private DayEvents() {}

  /**
   * Builds the timeline.
   *
   * @param plans the day's plans
   * @param trades the account's trades
   * @param hits the targets reached
   * @param from start of the window
   * @param to end of the window
   * @return moments in time order
   */
  static List<DayEvent> build(
      List<DayPlan> plans,
      List<DayTrade> trades,
      List<DayTargetHit> hits,
      Instant from,
      Instant to) {
    List<DayEvent> out = new ArrayList<>();
    for (DayPlan p : plans) {
      out.add(armed(p));
      if (p.closedAt() != null) {
        out.add(ended(p));
      }
    }
    for (DayTrade t : trades) {
      if (t.openedAt() != null) {
        out.add(
            new DayEvent(
                t.openedAt(),
                DayEvent.Kind.ENTRY,
                value(t.entryPrice()),
                "%s entered at %s (stop %s)."
                    .formatted(side(t.direction()), plain(t.entryPrice()), plain(t.stopPrice())),
                t.planId(),
                t.id()));
      }
      if (t.closedAt() != null) {
        out.add(t.openedAt() == null ? missed(t) : exit(t));
      }
    }
    for (DayTargetHit h : hits) {
      Matcher m = TARGET.matcher(h.detail() == null ? "" : h.detail().trim());
      if (m.matches()) {
        out.add(
            new DayEvent(
                h.at(),
                DayEvent.Kind.TARGET,
                parse(m.group(3)),
                "Target %s (%s) reached at %s; part banked, stop tightened."
                    .formatted(m.group(1), m.group(2), m.group(3)),
                null,
                h.tradeId()));
      }
    }
    return out.stream()
        .filter(e -> !e.at().isBefore(from) && e.at().isBefore(to))
        .sorted(Comparator.comparing(DayEvent::at).thenComparing(DayEvent::kind))
        .toList();
  }

  /** "AI plan: Buy at 2650 if reached; stop 2642, targets 2658 / 2666 / 2675. Reason". */
  private static DayEvent armed(DayPlan p) {
    String text =
        "%sAI plan: %s if the price reaches %s; stop %s, targets %s / %s / %s (conviction %d/5). %s"
            .formatted(
                p.reEntry() ? "Re-entry after a wick stop-out. " : "",
                p.direction() == Direction.LONG ? "Buy" : "Sell",
                plain(p.trigger()),
                plain(p.stop()),
                plain(p.target1()),
                plain(p.target2()),
                plain(p.target3()),
                p.conviction(),
                p.reason())
            .strip();
    return new DayEvent(p.createdAt(), DayEvent.Kind.PLAN, p.trigger(), text, p.id(), null);
  }

  /** "Trigger reached" for a fired plan, otherwise how it ended. */
  private static DayEvent ended(DayPlan p) {
    if (p.fired()) {
      return new DayEvent(
          p.closedAt(),
          DayEvent.Kind.TRIGGER,
          p.trigger(),
          "Trigger %s reached: the plan fired.".formatted(plain(p.trigger())),
          p.id(),
          null);
    }
    String why =
        switch (p.status()) {
          case "EXPIRED" -> "expired without the trigger";
          case "REPLACED" -> "replaced by a newer AI read";
          case "STOPPED_OUT_FIRST" -> "its stop traded before the trigger";
          default -> p.status().toLowerCase(Locale.ROOT).replace('_', ' ');
        };
    String detail = p.closedDetail() == null ? "" : " " + p.closedDetail().strip();
    return new DayEvent(
        p.closedAt(),
        DayEvent.Kind.PLAN_ENDED,
        null,
        ("Plan " + why + "." + detail).strip(),
        p.id(),
        null);
  }

  /** "Closed at 2662 by take-profit: +$24.00". */
  private static DayEvent exit(DayTrade t) {
    String how =
        t.exitReason() == null
            ? "closed"
            : switch (t.exitReason()) {
              case "STOP_LOSS" -> "stopped out";
              case "TAKE_PROFIT" -> "took profit";
              case "KILL_SWITCH" -> "closed by the kill switch";
              default -> "closed";
            };
    String result = t.pnl() == null ? "" : ": " + money(t.pnl());
    return new DayEvent(
        t.closedAt(),
        DayEvent.Kind.EXIT,
        value(t.exitPrice()),
        "%s %s at %s%s.".formatted(side(t.direction()), how, plain(t.exitPrice()), result),
        t.planId(),
        t.id());
  }

  /** The entry order was not filled in time. */
  private static DayEvent missed(DayTrade t) {
    return new DayEvent(
        t.closedAt(),
        DayEvent.Kind.ENTRY_MISSED,
        value(t.plannedEntry()),
        "%s entry at %s not filled; order cancelled."
            .formatted(side(t.direction()), plain(t.plannedEntry())),
        t.planId(),
        t.id());
  }

  private static String side(String direction) {
    return "SHORT".equals(direction) ? "Sell" : "Buy";
  }

  private static String plain(double price) {
    return plain(BigDecimal.valueOf(price));
  }

  private static String plain(BigDecimal price) {
    return price == null ? "–" : price.stripTrailingZeros().toPlainString();
  }

  private static Double value(BigDecimal price) {
    return price == null ? null : price.doubleValue();
  }

  private static Double parse(String price) {
    try {
      return Double.valueOf(price);
    } catch (NumberFormatException e) {
      return null;
    }
  }

  private static String money(BigDecimal pnl) {
    BigDecimal v = pnl.setScale(2, RoundingMode.HALF_UP);
    return (v.signum() < 0 ? "-$" : "+$") + v.abs().toPlainString();
  }
}
