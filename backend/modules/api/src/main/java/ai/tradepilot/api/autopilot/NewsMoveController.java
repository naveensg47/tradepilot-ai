package ai.tradepilot.api.autopilot;

import ai.tradepilot.context.impact.NewsKind;
import ai.tradepilot.signal.newsmove.NewsMoveRepository;
import ai.tradepilot.signal.newsmove.NewsMoveTrader;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * News trades on the News page (ADR-0168): their switch, their results and what was seen at the
 * newest releases. The trades themselves are in the normal trade list. Requires a signed-in user.
 */
@RestController
@RequestMapping("/api/v1/autopilot/news-move")
public class NewsMoveController {

  private final NewsMoveTrader trader;

  /**
   * @param trader the rule, its switch and its results
   */
  public NewsMoveController(NewsMoveTrader trader) {
    this.trader = trader;
  }

  /**
   * The switch, the results and the newest releases.
   *
   * @return the view
   */
  @GetMapping
  public NewsMoveView get() {
    NewsMoveTrader.State s = trader.state();
    return new NewsMoveView(
        s.enabled(),
        s.parkedItself(),
        s.results().closed(),
        s.results().won(),
        s.results().money(),
        s.results().r(),
        s.parkAtR(),
        s.reviewAfter(),
        s.readings().stream().map(ReadingView::of).toList());
  }

  /**
   * Starts or parks news trades; a running trade keeps its stop, target and time limit.
   *
   * @param body for example {@code {"enabled": true}}
   * @return the view after the change
   * @throws ResponseStatusException 400 when {@code enabled} is missing
   */
  @PutMapping
  public NewsMoveView change(@RequestBody ChangeRequest body) {
    if (body == null || body.enabled() == null) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Say whether to switch on or off.");
    }
    trader.switchTo(body.enabled());
    return get();
  }

  /**
   * Body of a change.
   *
   * @param enabled {@code true} to let new news trades start
   */
  public record ChangeRequest(Boolean enabled) {}

  /**
   * The card.
   *
   * @param enabled whether new news trades may start
   * @param parkedItself whether they switched themselves off after losing too much
   * @param closed closed trades so far
   * @param won closed trades that made money after fees
   * @param money profit or loss after fees
   * @param resultR the same, in multiples of what one trade risks
   * @param parkAtR losses, in multiples of a trade's risk, that park them
   * @param reviewAfter closed trades after which the trader should decide
   * @param readings what was seen at the newest releases, newest first
   */
  public record NewsMoveView(
      boolean enabled,
      boolean parkedItself,
      int closed,
      int won,
      BigDecimal money,
      BigDecimal resultR,
      BigDecimal parkAtR,
      int reviewAfter,
      List<ReadingView> readings) {}

  /**
   * One release.
   *
   * @param releasedAt when the news came out
   * @param kind which news
   * @param label its plain name
   * @param movePct gold's move in the first 5 seconds, percent; {@code null} when unknown
   * @param traded whether a trade was passed on to the safety checks
   * @param note what was done and why
   */
  public record ReadingView(
      Instant releasedAt,
      NewsKind kind,
      String label,
      BigDecimal movePct,
      boolean traded,
      String note) {

    /** Maps a stored reading. */
    static ReadingView of(NewsMoveRepository.Reading r) {
      return new ReadingView(
          r.releasedAt(), r.kind(), r.kind().label(), r.movePct(), r.traded(), r.note());
    }
  }
}
