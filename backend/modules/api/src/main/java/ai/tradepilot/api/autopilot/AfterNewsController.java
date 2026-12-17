package ai.tradepilot.api.autopilot;

import ai.tradepilot.risk.discipline.DisciplineEngine;
import ai.tradepilot.signal.afternews.AfterNews;
import ai.tradepilot.signal.afternews.AfterNewsSetup;
import java.math.BigDecimal;
import java.security.Principal;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The after-the-news card on the Autopilot page (ADR-0078): each high-impact release from the last
 * hour to the next day, where it stands for each watched instrument, the spike and the
 * follow-throughs or reversals found, and the earliest time the signed-in trader's own pause after
 * big news lets a trade in. Requires a signed-in user.
 */
@RestController
@RequestMapping("/api/v1/autopilot/after-news")
public class AfterNewsController {

  private final AfterNews afterNews;
  private final DisciplineEngine engine;

  /**
   * @param afterNews the after-the-news setup
   * @param engine the trader's discipline limits (the pause after big news)
   */
  public AfterNewsController(AfterNews afterNews, DisciplineEngine engine) {
    this.afterNews = afterNews;
    this.engine = engine;
  }

  /**
   * The releases for every watched instrument.
   *
   * @param principal signed-in user
   * @return whether the setup is on, the trader's pause, and one row per instrument and release
   */
  @GetMapping
  public AfterNewsView get(Principal principal) {
    int pause = engine.evaluate(Accounts.of(principal)).settings().blackoutAfterMinutes();
    List<ReleaseView> releases =
        afterNews.settings().symbols().stream()
            .flatMap(symbol -> afterNews.today(symbol).stream())
            .map(r -> ReleaseView.from(r, pause))
            .sorted(Comparator.comparing(ReleaseView::releasedAt))
            .toList();
    return new AfterNewsView(
        afterNews.settings().enabled(), afterNews.settings().windowMinutes(), pause, releases);
  }

  /**
   * The card's data.
   *
   * @param enabled whether the setup is on
   * @param windowMinutes how long after a release setups are looked for
   * @param pauseAfterMinutes the trader's own pause after big news; no trade starts before it ends
   * @param releases one row per instrument and release
   */
  public record AfterNewsView(
      boolean enabled, int windowMinutes, int pauseAfterMinutes, List<ReleaseView> releases) {}

  /**
   * One release for one instrument.
   *
   * @param symbol instrument
   * @param event for example {@code US CPI}
   * @param releasedAt when it comes out
   * @param spikeEndsAt when the first 5 minute candle closes
   * @param windowEndsAt when setups stop
   * @param tradesFrom the earliest time a trade may start under the trader's pause
   * @param phase WAITING, SPIKE, WATCHING or DONE
   * @param spikeHigh spike high once closed
   * @param spikeLow spike low once closed
   * @param moved whether the spike was big enough to trade after; {@code null} until known
   * @param setups follow-throughs and reversals found, oldest first
   */
  public record ReleaseView(
      String symbol,
      String event,
      Instant releasedAt,
      Instant spikeEndsAt,
      Instant windowEndsAt,
      Instant tradesFrom,
      String phase,
      BigDecimal spikeHigh,
      BigDecimal spikeLow,
      Boolean moved,
      List<SetupView> setups) {

    /** Converts a status row. */
    static ReleaseView from(AfterNews.ReleaseStatus s, int pauseMinutes) {
      Instant paused = s.releasedAt().plus(Duration.ofMinutes(pauseMinutes));
      return new ReleaseView(
          s.symbol(),
          s.event(),
          s.releasedAt(),
          s.spikeEndsAt(),
          s.windowEndsAt(),
          paused.isAfter(s.spikeEndsAt()) ? paused : s.spikeEndsAt(),
          s.phase().name(),
          s.spikeHigh(),
          s.spikeLow(),
          s.moved(),
          s.setups().stream().map(SetupView::from).toList());
    }
  }

  /**
   * One setup and code's suggested plan (the AI writes the real one).
   *
   * @param kind FOLLOW_THROUGH or REVERSAL
   * @param direction LONG or SHORT
   * @param headline plain words, for example "Move carried on up"
   * @param at close time of the candle that made it
   * @param entry suggested entry
   * @param stop suggested stop
   * @param target1 suggested first target
   * @param target2 suggested second target
   */
  public record SetupView(
      String kind,
      String direction,
      String headline,
      Instant at,
      BigDecimal entry,
      BigDecimal stop,
      BigDecimal target1,
      BigDecimal target2) {

    /** Converts a setup. */
    static SetupView from(AfterNewsSetup s) {
      return new SetupView(
          s.kind().name(),
          s.direction().name(),
          s.headline(),
          s.at(),
          s.entry(),
          s.stop(),
          s.target1(),
          s.target2());
    }
  }
}
