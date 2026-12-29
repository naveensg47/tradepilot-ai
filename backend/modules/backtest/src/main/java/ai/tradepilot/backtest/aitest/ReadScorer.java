package ai.tradepilot.backtest.aitest;

import ai.tradepilot.analysis.judge.ReadyTrade;
import ai.tradepilot.analysis.judge.SetupJudgement;
import ai.tradepilot.analysis.pasttest.PastReadJudge;
import ai.tradepilot.analysis.setup.Bars;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.signal.ailed.ArmedTrade;
import ai.tradepilot.signal.ailed.ReadyTradeBook;
import ai.tradepilot.signal.decision.Evaluation;
import ai.tradepilot.signal.decision.TradeSignal;
import java.math.BigDecimal;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Random;
import java.util.function.BiPredicate;

/**
 * Scores one past answer against what followed (ADR-0137): the up-or-down forecast, the trade it
 * took at the close and the waiting trades that got their price. Each trade passes the live checks
 * first and is compared with random entries on the same side, with the same stop and target
 * distances and the same costs, at random moments of the days around it. Without that comparison a
 * near target would look like skill.
 */
final class ReadScorer {

  private final AiTestSettings settings;
  private final BiPredicate<String, Instant> open;

  /**
   * @param settings holding time and random entries
   * @param open whether the autopilot could trade a market at a moment
   */
  ReadScorer(AiTestSettings settings, BiPredicate<String, Instant> open) {
    this.settings = settings;
    this.open = open;
  }

  /**
   * Scores an answer.
   *
   * @param market the market
   * @param at the close the AI was asked about
   * @param chanceHigherPct its forecast
   * @param judgement its read
   * @return the score, or empty when the candles after the moment are missing
   */
  Optional<ReadScore> score(
      PastMarket market, Instant at, int chanceHigherPct, SetupJudgement judgement) {
    Bars bars = market.bars();
    int next = bars.indexAtOrAfter(at.getEpochSecond());
    long horizon = at.plus(Duration.ofHours(PastReadJudge.FORECAST_HOURS)).getEpochSecond();
    int later = bars.indexAtOrAfter(horizon) - 1;
    if (next < 1
        || next >= bars.size()
        || bars.closeTime(next - 1) != at.getEpochSecond()
        || later < next
        || bars.closeTime(later) != horizon) {
      return Optional.empty();
    }
    double close = bars.close(next - 1);
    double movePct = (bars.close(later) - close) / close * 100;
    double atr = market.read(at).map(r -> r.indicators().atr14()).orElse(0.0);
    if (!(atr > 0)) {
      return Optional.empty();
    }

    TradeFollower follower = new TradeFollower(bars, market.costs(), settings.maxHold());
    Random random = new Random(Objects.hash(market.symbol(), at.getEpochSecond()));
    List<TradeScore> trades = new ArrayList<>();
    int refused = 0;
    int notReached = 0;
    Direction taken = null;
    if (judgement.trade()) {
      TradeSignal plan = accepted(market.check(judgement, price(close), at, atr));
      TradeScore score = plan == null ? null : follow(market, follower, plan, next, atr, random);
      if (score == null) {
        refused++;
      } else {
        taken = score.direction();
        trades.add(score);
      }
    }
    // The map holds one side only, as in live trading.
    Direction side = ReadyTradeBook.side(judgement.readyTrades(), taken);
    for (ReadyTrade idea : judgement.readyTrades()) {
      if (idea.direction() != side) {
        continue;
      }
      ArmedTrade armed =
          new ArmedTrade(
              null,
              market.symbol(),
              0L,
              idea,
              idea.conviction(),
              atr,
              close,
              at,
              at.plus(Duration.ofMinutes(idea.validMinutes())));
      Touch touch = touch(market.symbol(), bars, armed, next);
      if (touch == null) {
        notReached++;
        continue;
      }
      TradeSignal plan =
          accepted(
              market.check(
                  asTrade(idea),
                  price(touch.price()),
                  Instant.ofEpochSecond(bars.openTime(touch.index())),
                  atr));
      TradeScore score =
          plan == null
              ? null
              : follow(market, follower, plan, touch.index(), atr, random, true, touch.inside());
      if (score == null) {
        refused++;
      } else {
        trades.add(score);
      }
    }
    return Optional.of(new ReadScore(chanceHigherPct, movePct, trades, refused, notReached));
  }

  /**
   * Where a waiting trade was entered.
   *
   * @param index the candle
   * @param price the entry price
   * @param inside {@code true} when the price came inside the candle, {@code false} at its open
   */
  private record Touch(int index, double price, boolean inside) {}

  /** The entry of a waiting trade by the live rules, or {@code null} when it never came. */
  private Touch touch(String symbol, Bars bars, ArmedTrade armed, int from) {
    double trigger = armed.idea().trigger();
    for (int i = from; i < bars.size(); i++) {
      Instant opened = Instant.ofEpochSecond(bars.openTime(i));
      if (!opened.isBefore(armed.expiresAt()) || !open.test(symbol, opened)) {
        return null;
      }
      double first = bars.open(i);
      if (armed.stoppedBy(first)) {
        return null;
      }
      if (armed.triggeredBy(first)) {
        return armed.chasedBy(first) ? null : new Touch(i, first, false);
      }
      boolean triggered = armed.triggeredBy(bars.low(i)) || armed.triggeredBy(bars.high(i));
      if (triggered) {
        return new Touch(i, trigger, true);
      }
      if (armed.stoppedBy(bars.low(i)) || armed.stoppedBy(bars.high(i))) {
        return null;
      }
    }
    return null;
  }

  /** Follows a trade taken at the close. */
  private TradeScore follow(
      PastMarket market,
      TradeFollower follower,
      TradeSignal plan,
      int index,
      double atr,
      Random random) {
    return follow(market, follower, plan, index, atr, random, false, false);
  }

  /** Follows a trade and random ones like it; {@code null} when the candles end too early. */
  private TradeScore follow(
      PastMarket market,
      TradeFollower follower,
      TradeSignal plan,
      int index,
      double atr,
      Random random,
      boolean waiting,
      boolean inside) {
    int sign = plan.direction().sign();
    double entry = plan.levels().entry().doubleValue();
    double risk = Math.abs(entry - plan.levels().stop().doubleValue());
    double reward = Math.abs(plan.levels().target1().doubleValue() - entry);
    TradeFollower.Result result = follower.follow(index, sign, entry, risk, reward, inside, atr);
    if (result == null) {
      return null;
    }
    Chance chance = chance(market, follower, index, sign, risk, reward, inside, atr, random);
    if (chance == null) {
      return null;
    }
    return new TradeScore(
        plan.direction(),
        waiting,
        Instant.ofEpochSecond(market.bars().openTime(index)),
        entry,
        plan.levels().stop().doubleValue(),
        plan.levels().target1().doubleValue(),
        result.end().name(),
        result.netR(),
        chance.netR(),
        chance.won());
  }

  /**
   * What random entries of the same size did.
   *
   * @param netR average result
   * @param won share that reached the target
   */
  private record Chance(double netR, double won) {}

  /** Draws the random entries; {@code null} when hardly any could be followed. */
  private Chance chance(
      PastMarket market,
      TradeFollower follower,
      int index,
      int sign,
      double risk,
      double reward,
      boolean inside,
      double atr,
      Random random) {
    Bars bars = market.bars();
    long around = bars.openTime(index);
    long within = settings.randomWithin().toSeconds();
    int low = bars.indexAtOrAfter(around - within);
    int high = Math.min(bars.size(), bars.indexAtOrAfter(around + within));
    double total = 0;
    int won = 0;
    int followed = 0;
    for (int tries = 0;
        followed < settings.randomEntries() && tries < settings.randomEntries() * 4;
        tries++) {
      int i = random.nextInt(low, high);
      if (!open.test(market.symbol(), Instant.ofEpochSecond(bars.openTime(i)))) {
        continue;
      }
      TradeFollower.Result r = follower.follow(i, sign, bars.open(i), risk, reward, inside, atr);
      if (r == null) {
        continue;
      }
      followed++;
      total += r.netR();
      won += r.end() == TradeFollower.End.TARGET ? 1 : 0;
    }
    return followed < settings.randomEntries() / 2
        ? null
        : new Chance(total / followed, won / (double) followed);
  }

  /** The plan that would be traded, or {@code null} when the live checks refuse it. */
  private static TradeSignal accepted(Evaluation evaluation) {
    return evaluation instanceof Evaluation.Accepted a ? a.signal() : null;
  }

  /** A waiting trade as the judgement the live code makes of it when its price comes. */
  private static SetupJudgement asTrade(ReadyTrade idea) {
    return new SetupJudgement(
        true,
        idea.direction(),
        idea.setupType(),
        idea.conviction(),
        "",
        idea.reason(),
        List.of(),
        null,
        idea.plan());
  }

  private static BigDecimal price(double value) {
    return BigDecimal.valueOf(value);
  }
}
