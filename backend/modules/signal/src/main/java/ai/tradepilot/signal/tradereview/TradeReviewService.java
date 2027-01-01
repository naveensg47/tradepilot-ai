package ai.tradepilot.signal.tradereview;

import ai.tradepilot.analysis.judge.AiCallInfo;
import ai.tradepilot.analysis.judge.claude.ClaudeTradeReviewWriter;
import ai.tradepilot.analysis.tradereview.TradeReviewNotes;
import ai.tradepilot.analysis.tradereview.TradeReviewWriter;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.exchange.ExchangeOwner;
import ai.tradepilot.common.schedule.SlowJobs;
import ai.tradepilot.marketdata.CandleFeed;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Reviews every closed trade (ADR-0135). Once a minute it takes the newest closed trade without a
 * review, measures what the price did, has the AI write the review and stores it; some hours later
 * it adds what the price did after the exit. It reads the database instead of listening for a
 * close, so trades closed while the app was off are caught up and the trading code knows nothing of
 * it.
 */
@Service
public class TradeReviewService {

  private static final Logger log = LoggerFactory.getLogger(TradeReviewService.class);

  /** Tries before a review stays without the AI: enough to outlast a day's used-up AI budget. */
  static final int MAX_ATTEMPTS = 26;

  /** Wait before the AI is asked again for a review it could not write. */
  static final Duration RETRY_AFTER = Duration.ofHours(1);

  /** How long missing candles may hold a review up. */
  static final Duration WAIT_FOR_CANDLES = Duration.ofMinutes(30);

  private final TradeReviewRepository reviews;
  private final TradeReviewFacts facts;
  private final TradeReviewWriter writer;
  private final CandleFeed feed;
  private final TradeReviewSettings settings;
  private final ExchangeOwner owner;
  private final Clock clock;

  /**
   * @param reviews closed trades and their reviews
   * @param facts writes what the AI needs to know
   * @param writer the AI
   * @param feed real-market candles
   * @param settings on/off and times
   * @param owner whose trades are reviewed: the account that trades on the exchange
   * @param clock time source
   */
  public TradeReviewService(
      TradeReviewRepository reviews,
      TradeReviewFacts facts,
      TradeReviewWriter writer,
      CandleFeed feed,
      TradeReviewSettings settings,
      ExchangeOwner owner,
      Clock clock) {
    this.reviews = reviews;
    this.facts = facts;
    this.writer = writer;
    this.feed = feed;
    this.settings = settings;
    this.owner = owner;
    this.clock = clock;
  }

  /** Once a minute: at most one review, so catching up never crowds out the market reads. */
  @Scheduled(
      scheduler = SlowJobs.SCHEDULER,
      initialDelayString = "${tradepilot.trade-review.initial-delay:45s}",
      fixedDelayString = "${tradepilot.trade-review.every:60s}")
  public void run() {
    if (!settings.enabled() || owner.id().isEmpty()) {
      return;
    }
    try {
      reviewNext(owner.id().get());
    } catch (RuntimeException e) {
      log.error("Reviewing a closed trade failed", e);
    }
    try {
      followExits();
    } catch (RuntimeException e) {
      log.error("Following the price after closed trades failed", e);
    }
  }

  /** Reviews the next trade, if one waits. */
  void reviewNext(UUID user) {
    Instant now = clock.instant();
    Optional<ClosedTrade> next =
        reviews.nextToReview(
            user, now.minus(settings.lookBack()), now.minus(RETRY_AFTER), MAX_ATTEMPTS);
    if (next.isEmpty()) {
      return;
    }
    ClosedTrade trade = next.get();
    PricePath.During during = null;
    try {
      during = PricePath.during(trade, whileOpen(trade));
    } catch (RuntimeException e) {
      log.warn("Candles of closed trade #{} unavailable: {}", trade.id(), e.getMessage());
      if (trade.closedAt().isAfter(now.minus(WAIT_FOR_CANDLES))) {
        return; // tried again in a minute
      }
    }
    String text = facts.write(trade, reviews.steps(trade.id()), during, now);
    TradeReviewNotes notes = writer.write(text);
    AiCallInfo call = notes.call();
    reviews.save(
        new TradeReview(
            trade,
            now,
            notes.written(),
            notes.cause(),
            notes.wentRight(),
            notes.wentWrong(),
            notes.lesson(),
            notes.unavailable(),
            during == null ? null : during.best(),
            during == null ? null : during.worst(),
            null,
            text,
            ClaudeTradeReviewWriter.PROMPT_VERSION,
            call == null ? null : call.model(),
            call == null ? 0 : call.inputTokens(),
            call == null ? 0 : call.outputTokens()));
    if (notes.written()) {
      log.info(
          "TRADE REVIEW #{} {} {} ({} $): {}. Lesson: {}",
          trade.id(),
          trade.symbol(),
          trade.direction(),
          trade.pnl().toPlainString(),
          notes.cause(),
          notes.lesson());
    } else {
      log.warn("Trade #{} not reviewed by the AI yet: {}", trade.id(), notes.unavailable());
    }
  }

  /** Adds what the price did after the exit to reviews whose time is over. */
  void followExits() {
    Instant now = clock.instant();
    // One minute later, so the last candle is there. Trades out of reach of a review are left.
    Instant over = now.minus(settings.followFor()).minus(Duration.ofMinutes(1));
    for (TradeReview r :
        reviews.findToFollow(
            now.minus(settings.lookBack()).minus(settings.followFor()).minus(Duration.ofDays(1)),
            over)) {
      ClosedTrade t = r.trade();
      try {
        Instant end = t.closedAt().plus(settings.followFor());
        PricePath.after(t, feed.candles(t.symbol(), Timeframe.M1, t.closedAt(), end), end)
            .ifPresent(after -> {
              reviews.saveAfter(t.id(), after, now);
              log.info(
                  "Closed trade #{} {}: target 1 reached afterwards {}, best {}, worst {} points",
                  t.id(),
                  t.symbol(),
                  after.target1(),
                  after.best().toPlainString(),
                  after.worst().toPlainString());
            });
      } catch (RuntimeException e) {
        log.warn("Price after closed trade #{} unavailable: {}", t.id(), e.getMessage());
      }
    }
  }

  /** Candles of the open trade: small ones for a short trade, bigger ones for one over days. */
  private List<Candle> whileOpen(ClosedTrade t) {
    Duration open = Duration.between(t.openedAt(), t.closedAt());
    Timeframe size =
        open.compareTo(Duration.ofHours(12)) <= 0
            ? Timeframe.M1
            : open.compareTo(Duration.ofDays(3)) <= 0 ? Timeframe.M5 : Timeframe.M15;
    return feed.candles(t.symbol(), size, t.openedAt(), t.closedAt());
  }
}
