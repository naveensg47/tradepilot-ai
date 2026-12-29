package ai.tradepilot.api.autopilot;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.analysis.tradeopinion.TradeOpinionNotes;
import ai.tradepilot.analysis.tradeopinion.TradeVerdict;
import ai.tradepilot.common.exchange.ExchangeOwner;
import ai.tradepilot.signal.tradeopinion.TradeOpinion;
import ai.tradepilot.signal.tradeopinion.TradeOpinionRepository;
import ai.tradepilot.signal.tradeopinion.TradeOpinionService;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Web-layer tests of {@link TradeOpinionController} (ADR-0175). */
class TradeOpinionControllerTest {

  private static final UUID OWNER = UUID.fromString("11111111-1111-1111-1111-111111111111");
  private static final String URL = "/api/v1/autopilot/trade-opinions/9";

  private final TradeOpinionRepository opinions = mock(TradeOpinionRepository.class);
  private final TradeOpinionService service = mock(TradeOpinionService.class);
  private final MockMvc mvc =
      MockMvcBuilders.standaloneSetup(
              new TradeOpinionController(opinions, service, ExchangeOwner.of(OWNER)))
          .build();

  @Test
  void showsAWrittenOpinionAsFinal() throws Exception {
    // Written between the two questions: the page must not go on waiting.
    when(service.waiting(OWNER, 9)).thenReturn(true);
    when(opinions.find(OWNER, 9))
        .thenReturn(
            Optional.of(
                new TradeOpinion(
                    3,
                    Instant.EPOCH,
                    new TradeOpinionNotes(TradeVerdict.AGREES, "a", "b", "c", null, null))));

    mvc.perform(get(URL).principal(OWNER::toString))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.waiting").value(false))
        .andExpect(jsonPath("$.verdict").value("AGREES"))
        .andExpect(jsonPath("$.against").value("b"));
  }

  @Test
  void saysWhenOneIsStillToCome() throws Exception {
    when(service.waiting(OWNER, 9)).thenReturn(true);
    when(opinions.find(OWNER, 9)).thenReturn(Optional.empty());

    mvc.perform(get(URL).principal(OWNER::toString))
        .andExpect(jsonPath("$.waiting").value(true))
        .andExpect(jsonPath("$.verdict").isEmpty());
  }

  @Test
  void onlyForTheOwner() throws Exception {
    mvc.perform(get(URL).principal(() -> UUID.randomUUID().toString()))
        .andExpect(status().isForbidden());
  }
}
