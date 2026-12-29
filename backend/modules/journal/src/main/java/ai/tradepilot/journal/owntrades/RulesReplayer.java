package ai.tradepilot.journal.owntrades;

import static ai.tradepilot.journal.owntrades.HabitFinder.cents;

import ai.tradepilot.journal.owntrades.RulesReplay.Limits;
import ai.tradepilot.journal.owntrades.RulesReplay.Outcome;
import ai.tradepilot.journal.owntrades.RulesReplay.Rule;
import ai.tradepilot.journal.owntrades.RulesReplay.Step;
import ai.tradepilot.risk.discipline.DisciplineRules;
import ai.tradepilot.risk.discipline.DisciplineSettings;
import ai.tradepilot.risk.discipline.DrawdownBrake;
import ai.tradepilot.risk.discipline.TradeLedger;
import java.math.BigDecimal;
import java.math.MathContext;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;

/**
 * Replays the trader's own trades with the app's limits (ADR-0161). The limits are the autopilot's
 * own code ({@link DisciplineRules}, {@link DrawdownBrake}), so the page cannot promise something
 * the app does not do. A trade keeps its entry, exit and time; its result and costs grow and shrink
 * with its size.
 */
final class RulesReplayer {

  private static final MathContext MATH = MathContext.DECIMAL64;
  private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

  private static final String DOLLAR = "USD";

  /** Account lines that are results of trades; everything else moves money in or out. */
  private static final Set<String> TRADE_LINES =
      Set.of("cashflow", "trading fees", "funding", "liquidation_fee");

  private RulesReplayer() {}

  /**
   * Compares the trades as they were with the same trades under the rules.
   *
   * @param history the uploaded files
   * @param settings the trader's limits
   * @return the comparison
   * @throws IllegalArgumentException when Asset History does not give the balance at the first
   *     trade
   */
  static RulesReplay replay(AccountHistory history, DisciplineSettings settings) {
    List<OwnTrade> trades = TradeRebuilder.rebuild(history).trades();
    if (trades.isEmpty() || trades.getFirst().balance() == null) {
      throw new IllegalArgumentException(
          "This needs your balance at the first trade. Add Asset History for the same period as"
              + " Fill History.");
    }
    List<MoneyMove> moves = moves(history, trades.getFirst().openedAt());
    Map<String, BigDecimal> usualStops = usualStops(trades);

    List<Step> steps = new ArrayList<>();
    Set<Rule> rules = EnumSet.noneOf(Rule.class);
    Run run = null;
    for (Rule rule : Rule.values()) {
      rules.add(rule);
      run = new Run(settings, rules, moves, usualStops, trades.getFirst().balance());
      run.take(trades);
      steps.add(new Step(rule, run.taken, cents(run.net)));
    }
    Instant from = trades.getFirst().openedAt();
    BigDecimal deposits =
        HabitFinder.sum(
            history.entries().stream()
                .filter(e -> DOLLAR.equals(e.asset()) && "deposit".equals(e.type()))
                .filter(e -> !e.at().isBefore(from))
                .map(AccountHistory.Entry::amount)
                .toList());
    return new RulesReplay(
        limits(settings),
        cents(trades.getFirst().balance().add(deposits)),
        actual(trades),
        run.outcome(),
        steps,
        (int) trades.stream().filter(t -> t.stopPrice() != null).count());
  }

  /** The settings the page shows. */
  private static Limits limits(DisciplineSettings s) {
    return new Limits(
        s.riskPct(),
        s.maxLeverage(),
        s.maxTradesPerDay(),
        s.dailyLossPct(),
        s.lossStreak(),
        s.cooldownMinutes(),
        s.maxOpenPositions());
  }

  /** What really happened. */
  private static Outcome actual(List<OwnTrade> trades) {
    List<BigDecimal> results = trades.stream().map(OwnTrade::net).toList();
    return new Outcome(
        trades.size(),
        (int) trades.stream().filter(OwnTrade::win).count(),
        cents(HabitFinder.sum(trades.stream().map(OwnTrade::fees).toList())),
        cents(HabitFinder.sum(results)),
        cents(results.stream().reduce(BigDecimal.ZERO, BigDecimal::min)));
  }

  /** Dollars paid in or taken out after the first trade; assumed the same with the rules. */
  private static List<MoneyMove> moves(AccountHistory history, Instant from) {
    return history.entries().stream()
        .filter(e -> DOLLAR.equals(e.asset()) && !TRADE_LINES.contains(e.type()))
        .filter(e -> !e.at().isBefore(from))
        .map(e -> new MoneyMove(e.at(), e.amount()))
        .toList();
  }

  /**
   * The middle stop distance per market, as a share of the price. A trade without a stop of its own
   * is sized as if it had this one, because the app never trades without a stop.
   */
  private static Map<String, BigDecimal> usualStops(List<OwnTrade> trades) {
    Map<String, List<BigDecimal>> distances = new HashMap<>();
    for (OwnTrade trade : trades) {
      if (trade.stopPrice() != null) {
        distances
            .computeIfAbsent(trade.contract(), c -> new ArrayList<>())
            .add(stopDistance(trade));
      }
    }
    Map<String, BigDecimal> usual = new HashMap<>();
    distances.forEach((contract, values) -> {
      values.sort(Comparator.naturalOrder());
      usual.put(contract, values.get(values.size() / 2));
    });
    return usual;
  }

  /** Distance from the entry to the trade's own stop, as a share of the entry price. */
  private static BigDecimal stopDistance(OwnTrade trade) {
    return trade.entryPrice().subtract(trade.stopPrice()).abs().divide(trade.entryPrice(), MATH);
  }

  /**
   * Money paid in (positive) or taken out.
   *
   * @param at when
   * @param amount dollars
   */
  private record MoneyMove(Instant at, BigDecimal amount) {}

  /**
   * A trade as taken in the replay.
   *
   * @param trade the real trade
   * @param net its result at the replayed size
   * @param riskPct risk taken, in percent of the balance
   */
  private record Taken(OwnTrade trade, BigDecimal net, BigDecimal riskPct) {}

  /** One pass over the trades with a set of rules switched on. */
  private static final class Run {
    private final DisciplineSettings settings;
    private final Set<Rule> rules;
    private final Deque<MoneyMove> moves;
    private final Map<String, BigDecimal> usualStops;
    private final PriorityQueue<Taken> open =
        new PriorityQueue<>(Comparator.comparing((Taken t) -> t.trade().closedAt()));

    /** Newest first, as the rules expect it. */
    private final List<TradeLedger.ClosedTrade> closed = new ArrayList<>();

    /** Oldest first, for the drawdown brake. */
    private final List<BigDecimal> results = new ArrayList<>();

    private BigDecimal balance;
    private LocalDate day;
    private BigDecimal dayStart;
    private BigDecimal dayResult;
    private BigDecimal dayBest;
    private int dayTrades;
    private boolean dayLocked;
    private int taken;
    private int wins;
    private BigDecimal net = BigDecimal.ZERO;
    private BigDecimal fees = BigDecimal.ZERO;
    private BigDecimal worst = BigDecimal.ZERO;

    /** Starts with the balance the trader had before the first trade. */
    Run(
        DisciplineSettings settings,
        Set<Rule> rules,
        List<MoneyMove> moves,
        Map<String, BigDecimal> usualStops,
        BigDecimal balance) {
      this.settings = settings;
      this.rules = EnumSet.copyOf(rules);
      this.moves = new ArrayDeque<>(moves);
      this.usualStops = usualStops;
      this.balance = balance;
    }

    /** Goes through all trades in the order they were opened. */
    void take(List<OwnTrade> trades) {
      for (OwnTrade trade : trades) {
        settle(trade.openedAt());
        startDay(trade.openedAt());
        if (isAllowed(trade.openedAt())) {
          open(trade);
        }
      }
      settle(Instant.MAX);
    }

    /** Books every close and money move up to a time, in order. */
    private void settle(Instant until) {
      while (true) {
        Instant close = open.isEmpty() ? null : open.peek().trade().closedAt();
        Instant move = moves.isEmpty() ? null : moves.peek().at();
        boolean moveFirst = move != null && (close == null || move.isBefore(close));
        Instant next = moveFirst ? move : close;
        if (next == null || next.isAfter(until)) {
          return;
        }
        if (moveFirst) {
          // A withdrawal the smaller balance could not pay is limited to what is there.
          balance = balance.add(moves.poll().amount()).max(BigDecimal.ZERO);
        } else {
          close(open.poll());
        }
      }
    }

    /** Books a finished trade on the balance and the day it ended. */
    private void close(Taken t) {
      startDay(t.trade().closedAt());
      balance = balance.add(t.net());
      net = net.add(t.net());
      worst = worst.min(t.net());
      wins += t.net().signum() > 0 ? 1 : 0;
      dayResult = dayResult.add(t.net());
      dayBest = dayBest.max(dayResult);
      results.add(t.net());
      closed.addFirst(
          new TradeLedger.ClosedTrade(
              t.trade().contract(), t.trade().closedAt(), t.net(), t.riskPct()));
      // Checked at every close, as live: a later win on the same day does not unlock it.
      dayLocked |=
          DisciplineRules.lossLimitHit(dayResult, DisciplineRules.lossLimit(dayStart, settings));
    }

    /** Resets the day's counters at midnight in India. */
    private void startDay(Instant at) {
      LocalDate today = IndianTime.day(at);
      if (!today.equals(day)) {
        day = today;
        dayStart = balance;
        dayResult = BigDecimal.ZERO;
        dayBest = BigDecimal.ZERO;
        dayTrades = 0;
        dayLocked = false;
      }
    }

    /** Whether every rule that is switched on lets a new trade through. */
    private boolean isAllowed(Instant now) {
      boolean dayUsed =
          rules.contains(Rule.TRADES_PER_DAY) && DisciplineRules.tradesUsed(dayTrades, settings);
      boolean lossReached = rules.contains(Rule.DAILY_LOSS) && dayLocked;
      boolean onBreak =
          rules.contains(Rule.LOSS_BREAK)
              && DisciplineRules.cooldownUntil(closed, settings, now) != null;
      boolean full = rules.contains(Rule.OPEN_TRADES) && open.size() >= settings.maxOpenPositions();
      boolean goodDayOver =
          rules.contains(Rule.PROTECTION) && settings.goodDayStops() && isGoodDay();
      return !(dayUsed || lossReached || onBreak || full || goodDayOver);
    }

    /** Whether today's gain has reached the level at which the app protects it (ADR-0072). */
    private boolean isGoodDay() {
      return DisciplineRules.goodDayReached(
          dayBest, DisciplineRules.goodDayTarget(dayStart, settings));
    }

    /** Takes a trade at the size the rules allow. */
    private void open(OwnTrade trade) {
      DisciplineSettings s = settings;
      if (rules.contains(Rule.PROTECTION)) {
        if (DrawdownBrake.evaluate(results, balance, settings.drawdownBrakePct()).recovering()) {
          s = DisciplineRules.halfSize(s);
        }
        s = isGoodDay() ? DisciplineRules.halfSize(s) : s;
      }
      BigDecimal risk =
          DisciplineRules.allowedRisk(s, closed.isEmpty() ? null : closed.getFirst(), null);
      BigDecimal size = balance.multiply(s.maxLeverage());
      // Without the fee for a forced close, which nobody plans for when choosing a size.
      BigDecimal feeShare =
          trade.fees().subtract(trade.liquidationFee()).divide(trade.largestValue(), MATH);
      BigDecimal stop =
          trade.stopPrice() != null ? stopDistance(trade) : usualStops.get(trade.contract());
      if (stop != null) {
        // Losing at the stop costs the distance and the fees; together they may cost the risk.
        BigDecimal lossShare = stop.add(feeShare);
        size = size.min(balance.multiply(risk).divide(HUNDRED, MATH).divide(lossShare, MATH));
      }
      BigDecimal scale = size.divide(trade.largestValue(), MATH);
      open.add(new Taken(trade, trade.net().multiply(scale, MATH), risk));
      fees = fees.add(trade.fees().multiply(scale, MATH));
      taken++;
      dayTrades++;
    }

    /** The result of the pass. */
    Outcome outcome() {
      return new Outcome(taken, wins, cents(fees), cents(net), cents(worst));
    }
  }
}
