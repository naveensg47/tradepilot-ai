package ai.tradepilot.api.autopilot;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.risk.quiet.HolidayMode;
import ai.tradepilot.risk.quiet.QuietMarketRepository;
import ai.tradepilot.risk.quiet.QuietMarketSettings;
import ai.tradepilot.risk.quiet.QuietMarkets;
import ai.tradepilot.signal.pipeline.MarketHoursSettings;
import ai.tradepilot.signal.pipeline.WeekendPauseSettings;
import ai.tradepilot.signal.pipeline.WeekendPrep;
import ai.tradepilot.signal.pipeline.WeekendPrepSettings;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentMatchers;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Web-layer tests of {@link QuietMarketsController} on Christmas Eve 2026. */
class QuietMarketsControllerTest {

  private static final String URL = "/api/v1/autopilot/quiet-markets";

  private final QuietMarketRepository repository = mock(QuietMarketRepository.class);
  private MockMvc mvc;

  @BeforeEach
  void setUp() {
    when(repository.find()).thenReturn(Optional.empty());
    Clock clock = Clock.fixed(Instant.parse("2026-12-24T12:00:00Z"), ZoneOffset.UTC);
    QuietMarkets quiet = new QuietMarkets(repository, clock);
    MarketHoursSettings gold =
        new MarketHoursSettings(Map.of("XAUTUSD", new WeekendPauseSettings(true, null).window()));
    WeekendPrep prep = new WeekendPrep(gold, quiet, WeekendPrepSettings.defaults());
    mvc =
        MockMvcBuilders.standaloneSetup(new QuietMarketsController(quiet, prep, gold, clock))
            .build();
  }

  @Test
  void showsTheSwitchesTheHolidayAndGoldsEarlyWeekend() throws Exception {
    mvc.perform(get(URL))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.holidayMode").value("AUTO"))
        .andExpect(jsonPath("$.weekendPrep").value(true))
        .andExpect(jsonPath("$.scalpToSwing").value(true))
        .andExpect(jsonPath("$.holiday.name").value("Christmas Eve"))
        .andExpect(jsonPath("$.holiday.action").value("HALF_SIZE"))
        .andExpect(jsonPath("$.upcoming[0].name").value("Christmas Day"))
        .andExpect(jsonPath("$.upcoming[0].action").value("PAUSE"))
        .andExpect(jsonPath("$.weekends[0].symbol").value("XAUTUSD"));
  }

  @Test
  void changesOnlyTheFieldsGiven() throws Exception {
    mvc.perform(
            put(URL).contentType(MediaType.APPLICATION_JSON).content("{\"holidayMode\":\"PAUSE\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.holidayMode").value("PAUSE"))
        .andExpect(jsonPath("$.weekendPrep").value(true));

    verify(repository)
        .save(ArgumentMatchers.eq(new QuietMarketSettings(HolidayMode.PAUSE, true, true)), any());
  }

  @Test
  void rejectsAnEmptyChange() throws Exception {
    mvc.perform(put(URL).contentType(MediaType.APPLICATION_JSON).content("{}"))
        .andExpect(status().isBadRequest());
  }
}
