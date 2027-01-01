package ai.tradepilot.signal.tradeopinion;

import ai.tradepilot.analysis.judge.claude.ClaudeTradeOpinionWriter;
import ai.tradepilot.analysis.tradeopinion.TradeOpinionNotes;
import ai.tradepilot.analysis.tradeopinion.TradeOpinionWriter;
import ai.tradepilot.common.exchange.ExchangeOwner;
import ai.tradepilot.common.schedule.SlowJobs;
import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Asks the AI what it thinks of every trade a fixed rule took without it (ADR-0175). It looks for
 * trades that are already open and only writes to its own table, so the trading code knows nothing
 * of it: an opinion cannot stop, delay or change a trade, and neither can a missing one.
 */
@Service
public class TradeOpinionService {

  private static final Logger log = LoggerFactory.getLogger(TradeOpinionService.class);

  private final TradeOpinionRepository opinions;
  private final TradeOpinionFacts facts;
  private final TradeOpinionWriter writer;
  private final TradeOpinionSettings settings;
  private final ExchangeOwner owner;
  private final Clock clock;

  /**
   * @param opinions running rule trades and their opinions
   * @param facts writes what the AI needs to know
   * @param writer the AI
   * @param settings on/off and times
   * @param owner whose trades: the account that trades on the exchange
   * @param clock time source
   */
  public TradeOpinionService(
      TradeOpinionRepository opinions,
      TradeOpinionFacts facts,
      TradeOpinionWriter writer,
      TradeOpinionSettings settings,
      ExchangeOwner owner,
      Clock clock) {
    this.opinions = opinions;
    this.facts = facts;
    this.writer = writer;
    this.settings = settings;
    this.owner = owner;
    this.clock = clock;
  }

  /** Every few seconds: at most one opinion. A failure is logged and tried again. */
  @Scheduled(
      scheduler = SlowJobs.SCHEDULER,
      initialDelayString = "${tradepilot.trade-opinion.initial-delay:40s}",
      fixedDelayString = "${tradepilot.trade-opinion.every:15s}")
  public void run() {
    if (!settings.enabled() || owner.id().isEmpty()) {
      return;
    }
    try {
      giveNext(owner.id().get());
    } catch (RuntimeException e) {
      log.error("The opinion on a rule's trade failed", e);
    }
  }

  /** Gives the opinion on the next trade, if one waits. */
  void giveNext(UUID user) {
    Instant now = clock.instant();
    Optional<RuleTrade> next =
        opinions.next(user, now.minus(settings.within()), now.minus(settings.retryAfter()));
    if (next.isEmpty()) {
      return;
    }
    RuleTrade trade = next.get();
    String text = facts.write(trade, now);
    TradeOpinionNotes notes = writer.write(text);
    opinions.save(
        new TradeOpinion(trade.id(), now, notes), text, ClaudeTradeOpinionWriter.PROMPT_VERSION);
    if (notes.written()) {
      log.info(
          "AI OPINION on trade #{} {} {}: {}. For: {} Against: {}",
          trade.id(),
          trade.symbol(),
          trade.direction(),
          notes.verdict(),
          notes.inFavour(),
          notes.against());
    } else {
      log.warn("No AI opinion on trade #{} yet: {}", trade.id(), notes.unavailable());
    }
  }

  /**
   * Whether an opinion on the trade made from a decision is still to come.
   *
   * @param user whose trade
   * @param decisionId the decision
   * @return {@code true} while the AI will be asked (again)
   */
  public boolean waiting(UUID user, long decisionId) {
    return settings.enabled()
        && opinions.waiting(user, decisionId, clock.instant().minus(settings.within()));
  }
}
