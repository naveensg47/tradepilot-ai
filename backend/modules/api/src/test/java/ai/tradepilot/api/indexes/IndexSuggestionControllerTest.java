package ai.tradepilot.api.indexes;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.indexes.IndexAdvisor;
import ai.tradepilot.indexes.IndexSettings;
import ai.tradepilot.indexes.IndexSuggestion;
import ai.tradepilot.indexes.Side;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Web-layer test of {@link IndexSuggestionController}. */
class IndexSuggestionControllerTest {

  @Test
  void showsMarketsAndSuggestionsWithPrices() throws Exception {
    LocalDate day = LocalDate.of(2027, 1, 4);
    IndexAdvisor advisor = mock(IndexAdvisor.class);
    when(advisor.enabled()).thenReturn(true);
    when(advisor.markets())
        .thenReturn(
            List.of(
                new IndexAdvisor.MarketView(
                    new IndexSettings.Market("SENSEX", "Sensex", "^BSESN", 25),
                    new BigDecimal("82228.83"),
                    day,
                    Instant.EPOCH,
                    new BigDecimal("82500"),
                    new BigDecimal("81000"),
                    "Waiting.")));
    when(advisor.suggestions())
        .thenReturn(
            List.of(
                new IndexSuggestion(
                    7L,
                    "SENSEX",
                    day,
                    Side.SELL,
                    IndexSuggestion.State.RUNNING,
                    new BigDecimal("900"),
                    new BigDecimal("1800"),
                    25,
                    day.plusDays(1),
                    new BigDecimal("82000"),
                    null,
                    null,
                    null,
                    Instant.EPOCH)));

    MockMvcBuilders.standaloneSetup(new IndexSuggestionController(advisor))
        .build()
        .perform(get("/api/v1/indexes"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.markets[0].name").value("Sensex"))
        .andExpect(jsonPath("$.markets[0].lotSize").value(25))
        .andExpect(jsonPath("$.markets[0].buyAbove").value(82500))
        .andExpect(jsonPath("$.suggestions[0].side").value("SELL"))
        .andExpect(jsonPath("$.suggestions[0].stop").value(82900))
        .andExpect(jsonPath("$.suggestions[0].target").value(80200))
        .andExpect(jsonPath("$.suggestions[0].netPoints").isEmpty());
  }
}
