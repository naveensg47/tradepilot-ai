package ai.tradepilot.api.autopilot;

import ai.tradepilot.signal.openingbell.OpeningBell;
import ai.tradepilot.signal.openingbell.OpeningBellSetup;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The opening-bell card on the Autopilot page (ADR-0074): each watched instrument's London and New
 * York opens today, their opening ranges and the breakouts or fake-outs found. Requires a signed-in
 * user.
 */
@RestController
@RequestMapping("/api/v1/autopilot/opening-bell")
public class OpeningBellController {

  private final OpeningBell openingBell;

  /**
   * @param openingBell the opening-bell setup
   */
  public OpeningBellController(OpeningBell openingBell) {
    this.openingBell = openingBell;
  }

  /**
   * Today's opens for every watched instrument.
   *
   * @return whether the setup is on, and one row per instrument and open, soonest open first
   */
  @GetMapping
  public OpeningBellView get() {
    List<OpenView> opens =
        openingBell.settings().symbols().stream()
            .flatMap(symbol -> openingBell.today(symbol).stream())
            .map(OpenView::from)
            .sorted(Comparator.comparing(OpenView::opensAt))
            .toList();
    return new OpeningBellView(openingBell.settings().enabled(), opens);
  }

  /**
   * The card's data.
   *
   * @param enabled whether the setup is on
   * @param opens one row per instrument and open
   */
  public record OpeningBellView(boolean enabled, List<OpenView> opens) {}

  /**
   * One open of one instrument.
   *
   * @param symbol instrument
   * @param session for example {@code London open}
   * @param opensAt when it opens
   * @param rangeEndsAt when the opening range is set
   * @param windowEndsAt when setups stop for this open
   * @param phase WAITING, MARKING_RANGE, WATCHING or DONE
   * @param rangeHigh range high once set
   * @param rangeLow range low once set
   * @param setups breakouts and fake-outs found, oldest first
   */
  public record OpenView(
      String symbol,
      String session,
      Instant opensAt,
      Instant rangeEndsAt,
      Instant windowEndsAt,
      String phase,
      BigDecimal rangeHigh,
      BigDecimal rangeLow,
      List<SetupView> setups) {

    /** Converts a status row. */
    static OpenView from(OpeningBell.OpenStatus s) {
      return new OpenView(
          s.symbol(),
          s.session(),
          s.opensAt(),
          s.rangeEndsAt(),
          s.windowEndsAt(),
          s.phase().name(),
          s.rangeHigh(),
          s.rangeLow(),
          s.setups().stream().map(SetupView::from).toList());
    }
  }

  /**
   * One setup and code's suggested plan (the AI writes the real one).
   *
   * @param kind BREAKOUT or FAKEOUT
   * @param direction LONG or SHORT
   * @param headline plain words, for example "Breakout up"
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
    static SetupView from(OpeningBellSetup b) {
      return new SetupView(
          b.kind().name(),
          b.direction().name(),
          b.headline(),
          b.at(),
          b.entry(),
          b.stop(),
          b.target1(),
          b.target2());
    }
  }
}
