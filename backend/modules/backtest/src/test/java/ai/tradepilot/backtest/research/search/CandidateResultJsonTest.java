package ai.tradepilot.backtest.research.search;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

/**
 * Search results and adoptions stored before regime playbooks (ADR-0032) are JSON without the new
 * fields; they must still load, as strategies for every calm market.
 */
class CandidateResultJsonTest {

  private static final String STORED_BEFORE_PLAYBOOKS =
      """
      {"id":"abc","symbol":"BTCUSD","style":"INTRADAY","family":"EMA_CROSS",
       "params":{"fast":9,"slow":21},"timeframe":"15m","stopPoints":300.0,"targetPoints":600.0,
       "breakEvenAtR":1.0,"timeStopBars":24,
       "training":{"trades":40,"wins":20,"winRatePct":50.0,"totalR":8.0,"avgR":0.2,
         "profitFactor":1.4,"maxDrawdownR":3.0,"longestLosingStreak":4,"returnPct":4.0,
         "maxDrawdownPct":1.5},
       "unseen":{"trades":16,"wins":8,"winRatePct":50.0,"totalR":2.0,"avgR":0.12,
         "profitFactor":1.2,"maxDrawdownR":2.0,"longestLosingStreak":3,"returnPct":1.0,
         "maxDrawdownPct":1.0},
       "recent":{"trades":5,"wins":3,"winRatePct":60.0,"totalR":1.0,"avgR":0.2,
         "profitFactor":null,"maxDrawdownR":1.0,"longestLosingStreak":1,"returnPct":0.5,
         "maxDrawdownPct":0.5},
       "profitableQuarters":5,"quarters":7,"verdict":"HELD_UP",
       "curve":[{"t":1733011200,"r":0.0}]}
      """;

  @Test
  void aStrategyStoredBeforePlaybooksLoadsAsAnAllMarketStrategy() {
    CandidateResult c =
        JsonMapper.builder().build().readValue(STORED_BEFORE_PLAYBOOKS, CandidateResult.class);

    assertThat(c.id()).isEqualTo("abc");
    assertThat(c.regime()).isNull();
    assertThat(c.withTrendOnly()).isFalse();
    assertThat(c.byRegime()).isNull();
  }
}
