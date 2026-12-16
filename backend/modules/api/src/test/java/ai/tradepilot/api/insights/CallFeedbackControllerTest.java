package ai.tradepilot.api.insights;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.common.exchange.ExchangeOwner;
import ai.tradepilot.signal.feedback.CallFeedback;
import ai.tradepilot.signal.feedback.CallFeedbackService;
import ai.tradepilot.signal.feedback.Verdict;
import java.time.Instant;
import java.util.List;
import java.util.NoSuchElementException;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Web-layer tests of {@link CallFeedbackController} with a mocked service. */
class CallFeedbackControllerTest {

  private static final java.util.UUID OWNER = java.util.UUID.randomUUID();
  private static final java.security.Principal ME = () -> OWNER.toString();

  static final Instant AT = Instant.parse("2026-12-11T14:15:00Z");

  private final CallFeedbackService service = mock(CallFeedbackService.class);
  private final MockMvc mvc =
      MockMvcBuilders.standaloneSetup(new CallFeedbackController(service, ExchangeOwner.of(OWNER)))
          .build();

  @Test
  void givesAThumbsDownWithANote() throws Exception {
    when(service.give(12L, Verdict.BAD, "Late entry"))
        .thenReturn(
            new CallFeedback(
                12L, "XAUTUSD", AT, "SIGNAL", "SHORT", "SWEEP", Verdict.BAD, "Late entry", AT, AT));

    mvc.perform(
            put("/api/v1/insights/calls/12/feedback")
                .principal(ME)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"verdict\":\"BAD\",\"note\":\"Late entry\"}"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.decisionId").value(12))
        .andExpect(jsonPath("$.verdict").value("BAD"))
        .andExpect(jsonPath("$.note").value("Late entry"));
  }

  @Test
  void rejectsAMissingVerdictAndAnUnknownRead() throws Exception {
    mvc.perform(
            put("/api/v1/insights/calls/12/feedback")
                .principal(ME)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"note\":\"x\"}"))
        .andExpect(status().isBadRequest());

    when(service.give(99L, Verdict.GOOD, null)).thenThrow(new NoSuchElementException("none"));
    mvc.perform(
            put("/api/v1/insights/calls/99/feedback")
                .principal(ME)
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"verdict\":\"GOOD\"}"))
        .andExpect(status().isNotFound());
  }

  @Test
  void listsAndRemovesFeedback() throws Exception {
    when(service.lastDays(7)).thenReturn(List.of());
    mvc.perform(get("/api/v1/insights/calls/feedback").principal(ME)).andExpect(status().isOk());

    when(service.remove(anyLong())).thenReturn(false);
    mvc.perform(delete("/api/v1/insights/calls/5/feedback").principal(ME))
        .andExpect(status().isNotFound());
  }

  @Test
  void anotherAccountIsRefused() throws Exception {
    java.security.Principal other = () -> java.util.UUID.randomUUID().toString();
    mvc.perform(get("/api/v1/insights/calls/feedback").principal(other))
        .andExpect(status().isForbidden());
  }
}
