package ai.tradepilot.api.autopilot;

import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.signal.hours.HourPractice;
import ai.tradepilot.signal.hours.HourRule;
import ai.tradepilot.signal.hours.HourTrader;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * Trades at fixed hours on the Trades page (ADR-0209): the switch of gold's night return, its
 * testnet results and the practice of all rules. The trades themselves are in the normal trade
 * list. Requires a signed-in user.
 */
@RestController
@RequestMapping("/api/v1/autopilot/hour-trades")
public class HourTradeController {

  private final HourTrader trader;

  /**
   * @param trader the rules, the switch and the results
   */
  public HourTradeController(HourTrader trader) {
    this.trader = trader;
  }

  /**
   * The switch, the results and the practice.
   *
   * @return the view
   */
  @GetMapping
  public HourTradesView get() {
    HourTrader.State s = trader.state();
    return new HourTradesView(
        s.enabled(),
        s.parkedItself(),
        s.results().closed(),
        s.results().won(),
        s.results().money(),
        s.results().r(),
        s.note(),
        s.parkAtR(),
        s.reviewAfter(),
        s.countedFrom(),
        s.rules().stream().map(RuleView::of).toList());
  }

  /**
   * Starts or parks the gold rule's orders; a running trade keeps its stop, target and time limit.
   *
   * @param body for example {@code {"enabled": true}}
   * @return the view after the change
   * @throws ResponseStatusException 400 when {@code enabled} is missing
   */
  @PutMapping
  public HourTradesView change(@RequestBody ChangeRequest body) {
    if (body == null || body.enabled() == null) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Say whether to switch on or off.");
    }
    trader.switchTo(body.enabled());
    return get();
  }

  /**
   * Body of a change.
   *
   * @param enabled {@code true} to let new orders start
   */
  public record ChangeRequest(Boolean enabled) {}

  /**
   * The card.
   *
   * @param enabled whether the gold rule may place orders
   * @param parkedItself whether it switched itself off after losing too much
   * @param closed its closed testnet trades so far
   * @param won closed trades that made money after fees
   * @param money profit or loss after fees
   * @param resultR the same, in multiples of what one trade risks
   * @param note what its newest check found, or {@code null} before the first one
   * @param parkAtR losses, in multiples of a trade's risk, that park it
   * @param reviewAfter practice trades after which a rule's results are worth a decision
   * @param countedFrom first day whose practice trades count
   * @param rules each rule's practice
   */
  public record HourTradesView(
      boolean enabled,
      boolean parkedItself,
      int closed,
      int won,
      BigDecimal money,
      BigDecimal resultR,
      String note,
      BigDecimal parkAtR,
      int reviewAfter,
      LocalDate countedFrom,
      List<RuleView> rules) {}

  /**
   * One rule's practice on real prices.
   *
   * @param rule the rule
   * @param symbol its market
   * @param ordersToo whether it also places testnet orders
   * @param next when it looks at its market next
   * @param trades practice trades that count
   * @param won how many made money after costs
   * @param totalPct their results added up, percent of the price
   * @param latest the newest finished days, newest first
   */
  public record RuleView(
      HourRule rule,
      String symbol,
      boolean ordersToo,
      Instant next,
      int trades,
      int won,
      double totalPct,
      List<DayView> latest) {

    /** Maps one rule. */
    static RuleView of(HourTrader.RuleState s) {
      return new RuleView(
          s.rule(),
          s.rule().symbol(),
          s.ordersToo(),
          s.next(),
          s.trades(),
          s.won(),
          s.totalPct(),
          s.latest().stream().map(d -> DayView.of(s.rule(), d)).toList());
    }
  }

  /**
   * One finished day of a rule.
   *
   * @param at when it looked at its market
   * @param movePct the move it saw, percent
   * @param direction its trade's side, or {@code null} without a trade
   * @param resultPct the trade's result after costs, percent of the price, or {@code null}
   */
  public record DayView(Instant at, double movePct, Direction direction, Double resultPct) {

    /** Maps one day. */
    static DayView of(HourRule rule, HourPractice.Day d) {
      return new DayView(
          rule.startOn(d.day()).toInstant(), d.movePct(), d.direction(), d.resultPct());
    }
  }
}
