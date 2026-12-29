package ai.tradepilot.signal.secondlook;

import ai.tradepilot.analysis.judge.AiCallInfo;
import ai.tradepilot.analysis.judge.claude.ClaudeSecondLookJudge;
import ai.tradepilot.analysis.secondlook.SecondLookAnswer;
import ai.tradepilot.analysis.secondlook.SecondLookJudge;
import ai.tradepilot.marketdata.live.RealMarketPrices;
import ai.tradepilot.signal.ailed.ArmedTrade;
import ai.tradepilot.signal.ailed.EntrySecondLook;
import ai.tradepilot.signal.decision.Decision;
import ai.tradepilot.signal.decision.TradeSignal;
import java.math.BigDecimal;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

/**
 * Takes the second look before a waiting trade is entered (ADR-0134). The whole look, facts
 * included, gets at most {@link SecondLookSettings#maxWait()}; whatever goes wrong or takes too
 * long, the trade is entered as planned, so the look can stop a trade but never lose one by
 * failing. Each look is stored to be followed afterwards ({@link SecondLookFollower}).
 */
@Service
public class SecondLookService implements EntrySecondLook, DisposableBean {

  private static final Logger log = LoggerFactory.getLogger(SecondLookService.class);

  private final SecondLookSettings settings;
  private final SecondLookFacts facts;
  private final SecondLookJudge judge;
  private final SecondLookRepository looks;
  private final ObjectProvider<RealMarketPrices> prices;
  private final Clock clock;
  private final ExecutorService threads = Executors.newVirtualThreadPerTaskExecutor();

  /**
   * @param settings on/off and the longest wait
   * @param facts writes what the AI needs to know
   * @param judge the AI
   * @param looks stored looks
   * @param prices the real market's live prices; absent when live prices are off
   * @param clock time source
   */
  public SecondLookService(
      SecondLookSettings settings,
      SecondLookFacts facts,
      SecondLookJudge judge,
      SecondLookRepository looks,
      ObjectProvider<RealMarketPrices> prices,
      Clock clock) {
    this.settings = settings;
    this.facts = facts;
    this.judge = judge;
    this.looks = looks;
    this.prices = prices;
    this.clock = clock;
  }

  /** {@inheritDoc} */
  @Override
  public Look look(ArmedTrade trade, Decision source, TradeSignal plan, BigDecimal price) {
    if (!settings.enabled()) {
      return Look.NOT_TAKEN;
    }
    Instant started = clock.instant();
    long from = System.nanoTime();
    SecondLookAnswer answer = answer(trade, source, plan, price, started);
    long waited = Duration.ofNanos(System.nanoTime() - from).toMillis();
    BigDecimal priceNow = priceNow(trade.symbol());
    log.info(
        "SECOND LOOK #{} {} {} at {}: {} after {} ms, price now {} ({})",
        trade.id(),
        trade.symbol(),
        plan.direction(),
        price.toPlainString(),
        answer.verdict(),
        waited,
        priceNow == null ? "unknown" : priceNow.toPlainString(),
        answer.reason());
    store(row(trade, plan, answer, started, waited, priceNow));
    return switch (answer.verdict()) {
      case SKIP -> new Look(true, answer.reason(), priceNow);
      case ENTER -> new Look(false, "Second look before entering: " + answer.reason(), priceNow);
      case NO_ANSWER -> new Look(false, "No second look (%s)".formatted(answer.reason()), priceNow);
    };
  }

  /** Gathers the facts and asks, both inside the time allowed. */
  private SecondLookAnswer answer(
      ArmedTrade trade, Decision source, TradeSignal plan, BigDecimal price, Instant now) {
    Future<SecondLookAnswer> look =
        threads.submit(() -> judge.look(facts.write(trade, source, plan, price, now)));
    try {
      return look.get(settings.maxWait().toMillis(), TimeUnit.MILLISECONDS);
    } catch (TimeoutException e) {
      look.cancel(true);
      return none("The AI took longer than %d seconds".formatted(settings.maxWait().toSeconds()));
    } catch (InterruptedException e) {
      look.cancel(true);
      Thread.currentThread().interrupt();
      return none("The app was stopping");
    } catch (ExecutionException e) {
      log.error("Second look at ready trade #{} failed", trade.id(), e.getCause());
      return none("The check failed");
    }
  }

  /** No answer without a billed call. */
  private static SecondLookAnswer none(String why) {
    return SecondLookAnswer.none(why, null, BigDecimal.ZERO);
  }

  /** The real market's price now, or {@code null}. */
  private BigDecimal priceNow(String symbol) {
    RealMarketPrices live = prices.getIfAvailable();
    return live == null ? null : live.fresh(symbol).orElse(null);
  }

  /** The look as it is stored. */
  private static SecondLook row(
      ArmedTrade trade,
      TradeSignal plan,
      SecondLookAnswer answer,
      Instant at,
      long waited,
      BigDecimal priceNow) {
    AiCallInfo call = answer.call();
    return new SecondLook(
        null,
        trade.id(),
        trade.symbol(),
        plan.direction(),
        at,
        plan.levels().entry(),
        plan.levels().stop(),
        plan.levels().target1(),
        answer.verdict(),
        answer.reason(),
        waited,
        priceNow,
        ClaudeSecondLookJudge.PROMPT_VERSION,
        call == null ? null : call.model(),
        call == null ? 0 : call.inputTokens(),
        call == null ? 0 : call.outputTokens(),
        answer.costDollars(),
        null,
        null,
        null);
  }

  /** Stores the look; the entry goes on when storing fails. */
  private void store(SecondLook look) {
    try {
      looks.save(look);
    } catch (RuntimeException e) {
      log.error("Could not store the second look at ready trade #{}", look.readyTradeId(), e);
    }
  }

  /** Stops looks still running when the app shuts down. */
  @Override
  public void destroy() {
    threads.shutdownNow();
  }
}
