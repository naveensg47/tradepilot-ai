package ai.tradepilot.api.autopilot;

import ai.tradepilot.tracker.slow.SlowTrade;
import ai.tradepilot.tracker.slow.SlowTradeCheckpoint;
import ai.tradepilot.tracker.slow.SlowTradeStatus;
import ai.tradepilot.tracker.slow.SlowTrades;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

/**
 * The slow practice trades on the Trades page (ADR-0130): their switch, the trades and the record
 * so far. Requires a signed-in user. No order is ever sent for them.
 */
@RestController
@RequestMapping("/api/v1/autopilot/slow-trades")
public class SlowTradesController {

  private final SlowTrades slowTrades;

  /**
   * @param slowTrades the practice trades
   */
  public SlowTradesController(SlowTrades slowTrades) {
    this.slowTrades = slowTrades;
  }

  /**
   * The switch, the record and every trade, newest first.
   *
   * @return the view
   */
  @GetMapping
  public SlowTradesView get() {
    Map<String, SlowTradeCheckpoint> checked =
        slowTrades.checkpoints().stream()
            .collect(Collectors.toMap(SlowTradeCheckpoint::symbol, Function.identity()));
    List<SlowTrade> trades = slowTrades.trades();
    List<SlowTrade> closed = trades.stream().filter(t -> !t.isOpen()).toList();
    return new SlowTradesView(
        slowTrades.enabled(),
        closed.size(),
        (int) closed.stream().filter(t -> t.resultR().signum() > 0).count(),
        closed.stream().map(SlowTrade::resultR).reduce(BigDecimal.ZERO, BigDecimal::add),
        trades.stream().map(t -> SlowTradeView.from(t, checked.get(t.symbol()))).toList());
  }

  /**
   * Switches new practice trades on or off; an open one is still followed to its end.
   *
   * @param body for example {@code {"enabled": false}}
   * @return the view after the change
   * @throws ResponseStatusException 400 when {@code enabled} is missing
   */
  @PutMapping
  public SlowTradesView change(@RequestBody ChangeRequest body) {
    if (body == null || body.enabled() == null) {
      throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Say whether to switch on or off.");
    }
    slowTrades.switchTo(body.enabled());
    return get();
  }

  /**
   * Body of a change.
   *
   * @param enabled {@code true} to let new practice trades start
   */
  public record ChangeRequest(Boolean enabled) {}

  /**
   * The Slow trades card.
   *
   * @param enabled whether new practice trades may start
   * @param closed trades that ended
   * @param won trades that ended with a profit after costs
   * @param totalR sum of the results, in amounts risked
   * @param trades every trade, newest first
   */
  public record SlowTradesView(
      boolean enabled, int closed, int won, BigDecimal totalR, List<SlowTradeView> trades) {}

  /**
   * One practice trade.
   *
   * @param id its id
   * @param symbol instrument
   * @param direction LONG or SHORT
   * @param status OPEN, TARGET or STOPPED
   * @param openedAt when it opened
   * @param entry entry price
   * @param stop stop price
   * @param target target price
   * @param closedAt when it ended; {@code null} while open
   * @param exitPrice price it ended at; {@code null} while open
   * @param resultPoints points after costs; {@code null} while open
   * @param resultR result in amounts risked; {@code null} while open
   * @param lastPrice newest hourly close of an open trade; {@code null} once it ended
   * @param checkedAt when that hour ended; {@code null} once it ended
   */
  public record SlowTradeView(
      long id,
      String symbol,
      String direction,
      SlowTradeStatus status,
      Instant openedAt,
      BigDecimal entry,
      BigDecimal stop,
      BigDecimal target,
      Instant closedAt,
      BigDecimal exitPrice,
      BigDecimal resultPoints,
      BigDecimal resultR,
      BigDecimal lastPrice,
      Instant checkedAt) {

    /** Checks run on 1 hour candles. */
    private static final Duration HOUR = Duration.ofHours(1);

    /** Builds the view of one trade, with the newest price while it is open. */
    static SlowTradeView from(SlowTrade t, SlowTradeCheckpoint checked) {
      boolean live = t.isOpen() && checked != null;
      return new SlowTradeView(
          t.id(),
          t.symbol(),
          t.direction().name(),
          t.status(),
          t.openedAt(),
          t.entry(),
          t.stop(),
          t.target(),
          t.closedAt(),
          t.exitPrice(),
          t.resultPoints(),
          t.resultR(),
          live ? checked.price() : null,
          live ? checked.openTime().plus(HOUR) : null);
    }
  }
}
