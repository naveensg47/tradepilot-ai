package ai.tradepilot.backtest.pastday;

import ai.tradepilot.analysis.judge.AiTradePlan;
import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.pasttest.PastQuestion;
import ai.tradepilot.analysis.pasttest.PastReadJudge;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.HardDay;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.indexes.DayPlan;
import ai.tradepilot.indexes.IndexPastDays;
import ai.tradepilot.indexes.PaperTrade;
import ai.tradepilot.indexes.PaperType;
import ai.tradepilot.indexes.PastTape;
import ai.tradepilot.indexes.Side;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;

/** Past days of Nifty 50 and Sensex, traded with one lot of weekly options (ADR-0200). */
@Component
class IndexDayReplayer implements DayReplayer {

  /** The AI must be at least this sure, as in live trading. */
  static final int SMALLEST_CONVICTION = 3;

  private static final String ESTIMATED =
      "Option prices are estimated from the index and India VIX, one lot per trade, charges"
          + " included. Real prices will differ.";

  /**
   * The rules were chosen on prices up to the end of 2026 (ADR-0198), so only later days are new.
   */
  private static final LocalDate RULES_CHOSEN = LocalDate.of(2027, 1, 1);

  private static final String HINDSIGHT =
      "The strategies were chosen with prices that include this day, so their result here can look"
          + " better than it will be.";

  private static final String OLD =
      "An old day is traded by the built-in rules with today's lot size and expiry weekday. India VIX"
          + " stays at its morning value, so options would have moved more than shown here.";

  private final IndexPastDays days;
  private final PastReadJudge judge;

  /**
   * @param days plays past days of the indexes
   * @param judge knows the AI's instructions
   */
  IndexDayReplayer(IndexPastDays days, PastReadJudge judge) {
    this.days = days;
    this.judge = judge;
  }

  /** {@inheritDoc} */
  @Override
  public List<DayMarket> markets() {
    List<LocalDate> known = days.days();
    return days.markets().stream()
        .map(m -> new DayMarket(m.key(), m.name(), "ZERODHA", known))
        .toList();
  }

  /** {@inheritDoc} */
  @Override
  public List<HardDay> hardest(String market) {
    return days.hardest(market);
  }

  /** {@inheritDoc} */
  @Override
  public HardDays.Stakes stakes(UUID userId) {
    return null;
  }

  /** {@inheritDoc} */
  @Override
  public DayChart chart(String market, LocalDate day) {
    return new DayChart(
        "Asia/Kolkata",
        "INR",
        IndexPastDays.open(day),
        IndexPastDays.close(day),
        days.chart(days.load(market, day)).stream()
            .map(c -> new DayChart.Bar(c.start(), c.open(), c.high(), c.low(), c.close()))
            .toList());
  }

  /** {@inheritDoc} */
  @Override
  public DayChain chain(String market, LocalDate day) {
    PastTape tape = days.load(market, day);
    return new DayChain(tape.market().lotSize(), true, days.chains(tape));
  }

  /** {@inheritDoc} */
  @Override
  public DayResult rules(UUID userId, String market, LocalDate day) {
    PastTape tape = days.load(market, day);
    List<PaperTrade> played = days.rules(tape);
    List<DayTrade> trades =
        played.stream()
            .map(t -> trade(tape, t, t.by() == null ? t.type().strategy() : t.by().name()))
            .toList();
    List<String> notes = new ArrayList<>(List.of(ESTIMATED));
    if (days.archived(market, day)) {
      notes.add(OLD);
    }
    if (day.isBefore(RULES_CHOSEN)) {
      notes.add(HINDSIGHT);
    } else if (played.stream().anyMatch(t -> t.by() != null)) {
      notes.add(
          "A strategy you picked after this day was found with prices that include it, so its"
              + " result here can look better than it will be.");
    }
    return new DayResult(trades, List.of(), notes);
  }

  /** {@inheritDoc} */
  @Override
  public String version() {
    return judge.indexDayVersion().tag();
  }

  /** {@inheritDoc} */
  @Override
  public List<Integer> steps() {
    return List.of(60, 30, 15);
  }

  /** {@inheritDoc} */
  @Override
  public List<Instant> moments(String market, LocalDate day, Duration every) {
    return days.moments(days.load(market, day), every);
  }

  /** {@inheritDoc} */
  @Override
  public PastQuestion question(String market, LocalDate day, Instant at) {
    return PastQuestion.ofText(
        Long.toString(at.getEpochSecond()), days.facts(days.load(market, day), at));
  }

  /** {@inheritDoc} */
  @Override
  public DayResult answers(String market, LocalDate day, List<DayAnswer> answers) {
    PastTape tape = days.load(market, day);
    List<DayPlan> plans = new ArrayList<>();
    List<DayResult.Missed> missed = new ArrayList<>();
    for (DayAnswer answer : answers) {
      SetupJudgement read = answer.judgement();
      if (read == null || !read.trade()) {
        continue;
      }
      DayPlan plan = read.plan() == null ? null : plan(answer.at(), read);
      if (plan == null) {
        missed.add(new DayResult.Missed(answer.at(), "A trade", "The AI gave no stop and target."));
      } else if (read.conviction() < SMALLEST_CONVICTION) {
        missed.add(missed(plan, "The AI was not sure enough."));
      } else {
        plans.add(plan);
      }
    }
    IndexPastDays.Played played = days.plans(tape, plans);
    played.refused().forEach((plan, why) -> missed.add(missed(plan, why)));
    missed.sort(Comparator.comparing(DayResult.Missed::at));
    return new DayResult(
        played.trades().stream().map(t -> trade(tape, t, "The AI's own plan")).toList(),
        missed,
        List.of(ESTIMATED, "The AI did not see news, volume or option prices."));
  }

  /** {@inheritDoc} */
  @Override
  public DayResult orders(String market, LocalDate day, List<PlayerOrder> orders) {
    List<DayPlan> plans =
        orders.stream()
            .map(o ->
                new DayPlan(
                    o.at(),
                    PaperType.valueOf(o.type().name()),
                    Side.valueOf(o.side().name()),
                    o.stop(),
                    o.target(),
                    Words.OWN_REASON,
                    o.closeAt()))
            .toList();
    PastTape tape = days.load(market, day);
    IndexPastDays.Played played = days.plans(tape, plans);
    List<DayResult.Missed> missed = new ArrayList<>();
    played.refused().forEach((plan, why) -> missed.add(missed(plan, why)));
    return new DayResult(
        played.trades().stream().map(t -> trade(tape, t, Words.OWN_TRADE)).toList(),
        missed,
        List.of(ESTIMATED));
  }

  /** The AI's read as a plan for the options desk. */
  private static DayPlan plan(Instant at, SetupJudgement read) {
    AiTradePlan plan = read.plan();
    TradingStyle style = plan.style() == null ? TradingStyle.INTRADAY : plan.style();
    return new DayPlan(
        at,
        PaperType.valueOf(style.name()),
        read.direction() == Direction.LONG ? Side.BUY : Side.SELL,
        plan.stop(),
        plan.target1(),
        read.summary() == null ? read.reasoning() : read.summary());
  }

  private static DayResult.Missed missed(DayPlan plan, String why) {
    return new DayResult.Missed(
        plan.at(), Words.trade(plan.type().name(), plan.side().name()), why);
  }

  /** A paper trade for the screen. */
  private DayTrade trade(PastTape tape, PaperTrade t, String strategy) {
    return new DayTrade(
        t.type().name(),
        strategy,
        t.side().name(),
        t.reason(),
        t.openedAt(),
        t.entryIndex().doubleValue(),
        number(t.stopIndex()),
        number(t.targetIndex()),
        t.closedAt(),
        number(t.exitIndex()),
        t.open() ? "OPEN" : t.exitReason().name(),
        t.net(),
        t.maxLoss(),
        DayOptions.of(t, days.path(tape, t), IndexPastDays.open(tape.day())));
  }

  private static Double number(BigDecimal value) {
    return value == null ? null : value.doubleValue();
  }
}
