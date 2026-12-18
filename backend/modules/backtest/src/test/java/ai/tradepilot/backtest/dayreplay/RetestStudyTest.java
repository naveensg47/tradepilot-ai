package ai.tradepilot.backtest.dayreplay;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import ai.tradepilot.analysis.regime.MarketRegime;
import ai.tradepilot.backtest.dayreplay.RetestStudy.Clearance;
import ai.tradepilot.backtest.dayreplay.RetestStudy.Rule;
import ai.tradepilot.backtest.research.engine.CostModel;
import ai.tradepilot.backtest.research.engine.SimulatedTrade;
import ai.tradepilot.backtest.research.engine.TradingRules;
import ai.tradepilot.backtest.research.regime.RegimeLabeller;
import ai.tradepilot.backtest.research.regime.RegimeLabels;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.strategy.PlaybookRegime;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.Test;

class RetestStudyTest {
  private static final Instant T = Instant.parse("2026-12-14T01:00:00Z");
  private static final Clearance OK = new Clearance(1, T.plusSeconds(120), true, 300);
  private static final CostModel COST = new CostModel(.0002, .0005, .18, .5);
  private static final TradingRules LIMITS = new TradingRules(3, 2, 2, 3600, ZoneOffset.UTC, false);
  private final RegimeLabeller labels = mock(RegimeLabeller.class);
  private static final Rule GOLD =
      new Rule("retest-1", "XAUTUSD", Direction.LONG, PlaybookRegime.TRENDING, 2, 10, 0.25, 3);
  private static final Rule BTC =
      new Rule("retest-1", "BTCUSD", Direction.SHORT, PlaybookRegime.TRENDING, 2, 200, 0.25, 3);

  private Candle bar(String s, int i, double open, double high, double low, double close) {
    return new Candle(
        s,
        Timeframe.M1,
        T.plusSeconds(60L * i),
        BigDecimal.valueOf(open),
        BigDecimal.valueOf(high),
        BigDecimal.valueOf(low),
        BigDecimal.valueOf(close),
        BigDecimal.ONE);
  }

  private RetestStudy.Pair compare(
      List<Rule> rules,
      Clearance clearance,
      CostModel costs,
      MarketRegime first,
      MarketRegime last,
      double next,
      double high,
      double low) {
    Rule r = rules.getFirst();
    String s = r.symbol();
    int sign = r.direction().sign();
    double p = sign > 0 ? 4000 : 90000;
    double jump = p + sign * r.targetPoints();
    var plan =
        new DayPlan(
            1,
            s,
            r.direction(),
            "BREAKOUT",
            4,
            p,
            p - sign * r.targetPoints(),
            p + sign * 2 * r.targetPoints(),
            0,
            0,
            2,
            "test",
            T,
            T.plusSeconds(600),
            "EXPIRED",
            T.plusSeconds(20),
            "The price jumped to "
                + jump
                + ", a third of the way to TP1 past the trigger; not chasing",
            false);
    var history =
        List.of(
            bar(s, 0, p, Math.max(p, jump), Math.min(p, jump), jump),
            bar(s, 1, p, p + 2, p - 2, p + sign),
            bar(s, 2, next, high, low, next));
    when(labels.label(Timeframe.M1, history.subList(0, 2)))
        .thenReturn(new byte[] {RegimeLabels.code(first), RegimeLabels.code(last)});
    return RetestStudy.compare(
        plan, history, T.plusSeconds(180), rules, labels, clearance, costs, LIMITS);
  }

  private RetestStudy.Pair gold(
      List<Rule> rules,
      Clearance clearance,
      CostModel costs,
      MarketRegime first,
      MarketRegime last) {
    return compare(rules, clearance, costs, first, last, 4001, 4012, 4000);
  }

  @Test
  void comparesSameSkipWithSignedCostedTargets() {
    var up = MarketRegime.TRENDING_UP;
    var down = MarketRegime.TRENDING_DOWN;
    var gold = gold(List.of(GOLD), OK, COST, up, up);
    assertThat(compare(List.of(BTC), OK, COST, down, down, 89998, 90001, 89790).decision())
        .isEqualTo("RISK_LIMIT");
    var btc =
        compare(
            List.of(BTC),
            new Clearance(1, OK.at(), true, 350),
            COST,
            down,
            down,
            89998,
            90001,
            89790);
    for (var pair : List.of(gold, btc)) {
      assertThat(pair.baseline()).isEqualTo("CHASED");
      assertThat(pair.trade().reason()).isEqualTo(SimulatedTrade.Exit.TARGET);
      assertThat(pair.trade().costR()).isPositive();
    }
    assertThat(gold.trade().entryPrice()).isEqualTo(4001.5);
    assertThat(gold.trade().exitPrice()).isEqualTo(4011.5);
    assertThat(btc.trade().exitPrice()).isEqualTo(89797.5);
  }

  @Test
  void noRecoveryOnConflictsUnstableOrWrongRegimes() {
    var up = MarketRegime.TRENDING_UP;
    assertThat(gold(List.of(GOLD, GOLD), OK, COST, up, up).decision()).isEqualTo("CONFLICT");
    assertThat(gold(List.of(GOLD), OK, COST, MarketRegime.RANGING, up).decision())
        .isEqualTo("NO_STABLE_RULE");
    for (var last : List.of(MarketRegime.CHAOTIC, MarketRegime.TRENDING_DOWN))
      assertThat(gold(List.of(GOLD), OK, COST, up, last).decision()).isEqualTo("REGIME_BLOCK");
  }

  @Test
  void vetoesMissingOrStaleRiskHighCostsAndGaps() {
    var up = MarketRegime.TRENDING_UP;
    assertThat(gold(List.of(GOLD), null, COST, up, up).trade()).isNull();
    assertThat(gold(List.of(GOLD), new Clearance(1, T, true, 300), COST, up, up).trade()).isNull();
    assertThat(gold(List.of(GOLD), new Clearance(1, OK.at(), true, 5), COST, up, up).decision())
        .isEqualTo("RISK_LIMIT");
    assertThat(gold(List.of(GOLD), OK, COST.stressed(4), up, up).decision())
        .isEqualTo("NET_REWARD");
    assertThat(compare(List.of(GOLD), OK, COST, up, up, 4010, 4012, 4000).decision())
        .isEqualTo("GAP_OR_CHASE");
  }

  @Test
  void countsLossBeforeTargetAndCensorsIncompleteOutcomes() {
    var up = MarketRegime.TRENDING_UP;
    assertThat(compare(List.of(GOLD), OK, COST, up, up, 4001, 4012, 3980).trade().reason())
        .isEqualTo(SimulatedTrade.Exit.STOP);
    assertThat(compare(List.of(GOLD), OK, COST, up, up, 4001, 4002, 4000).decision())
        .isEqualTo("UNRESOLVED");
  }
}
