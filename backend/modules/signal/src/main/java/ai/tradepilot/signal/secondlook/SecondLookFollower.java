package ai.tradepilot.signal.secondlook;

import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.CandleFeed;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * Follows every second look to its first target or its stop (ADR-0134), entered or skipped, on the
 * real market's 1 minute candles. A look is settled once, so running twice does no harm, and one
 * missed while the app was down is caught up from the candles.
 */
@Component
public class SecondLookFollower {

  private static final Logger log = LoggerFactory.getLogger(SecondLookFollower.class);

  private final SecondLookRepository looks;
  private final CandleFeed feed;
  private final SecondLookSettings settings;
  private final Clock clock;

  /**
   * @param looks stored looks
   * @param feed real-market candles
   * @param settings how long a look is followed
   * @param clock time source
   */
  public SecondLookFollower(
      SecondLookRepository looks, CandleFeed feed, SecondLookSettings settings, Clock clock) {
    this.looks = looks;
    this.feed = feed;
    this.settings = settings;
    this.clock = clock;
  }

  /** Every 5 minutes: settles the looks whose target or stop has come. */
  @Scheduled(cron = "20 */5 * * * *")
  public void run() {
    try {
      looks.findOpen().forEach(this::follow);
    } catch (RuntimeException e) {
      log.warn("Following the second looks failed: {}", e.getMessage(), e);
    }
  }

  /** Follows one look; a failure leaves it open for the next round. */
  private void follow(SecondLook look) {
    try {
      Instant now = clock.instant();
      // Two minutes past the end, so the candle that proves the time ran out is there too.
      Instant end =
          look.lookedAt().plus(settings.followFor()).plus(Timeframe.M1.duration().multipliedBy(2));
      List<Candle> closed =
          feed
              .candles(
                  look.symbol(),
                  Timeframe.M1,
                  Timeframe.M1.floor(look.lookedAt()),
                  end.isBefore(now) ? end : now)
              .stream()
              .filter(c -> !c.closeTime().isAfter(now))
              .toList();
      SecondLookScorer.score(look, closed, settings.followFor())
          .ifPresent(result -> {
            looks.settle(look.id(), result);
            log.info(
                "Second look #{} {} {} ({}): {} {} points",
                look.id(),
                look.symbol(),
                look.direction(),
                look.verdict(),
                result.outcome(),
                result.points().toPlainString());
          });
    } catch (RuntimeException e) {
      log.warn("Second look #{} could not be followed: {}", look.id(), e.getMessage());
    }
  }
}
