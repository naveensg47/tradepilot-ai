package ai.tradepilot.api.insights;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.common.exchange.ExchangeOwner;
import ai.tradepilot.signal.ask.AskRefusedException;
import ai.tradepilot.signal.ask.AskRefusedException.Reason;
import ai.tradepilot.signal.ask.AskService;
import ai.tradepilot.signal.ask.ChartQuestion;
import java.math.BigDecimal;
import java.security.Principal;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Web-layer tests of {@link ChartQuestionController} with a mocked service. */
class ChartQuestionControllerTest {

  private static final UUID OWNER = UUID.randomUUID();
  private static final Principal ME = () -> OWNER.toString();
  private static final ChartQuestion ANSWERED =
      new ChartQuestion(
          1L,
          OWNER,
          "XAUTUSD",
          Instant.parse("2026-12-22T10:00:00Z"),
          new BigDecimal("3631.50"),
          "Why?",
          "Sellers wait there.",
          null,
          "v1",
          "m",
          1,
          1,
          BigDecimal.ONE);

  private final AskService service = mock(AskService.class);
  private final MockMvc mvc =
      MockMvcBuilders.standaloneSetup(new ChartQuestionController(service, ExchangeOwner.of(OWNER)))
          .build();

  @Test
  void answersInTheBrowsersTimeZone() throws Exception {
    when(service.ask(OWNER, "XAUTUSD", "Why?", ZoneId.of("Asia/Kolkata"))).thenReturn(ANSWERED);

    mvc.perform(question("Asia/Kolkata"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.answer").value("Sellers wait there."))
        .andExpect(jsonPath("$.price").value("3631.5"))
        .andExpect(jsonPath("$.costDollars").doesNotExist());
  }

  @Test
  void anUnknownTimeZoneBecomesUtc() throws Exception {
    when(service.ask(any(), anyString(), anyString(), any())).thenReturn(ANSWERED);

    mvc.perform(question("Mars/Base")).andExpect(status().isOk());

    verify(service).ask(OWNER, "XAUTUSD", "Why?", ZoneOffset.UTC);
  }

  @ParameterizedTest
  @CsvSource({"OFF, 409", "BUSY, 409", "LIMIT, 429", "UNAVAILABLE, 503"})
  void saysWhyAQuestionWasRefused(Reason reason, int expected) throws Exception {
    when(service.ask(any(), anyString(), anyString(), any()))
        .thenThrow(new AskRefusedException(reason, "why"));

    mvc.perform(question("UTC")).andExpect(status().is(expected));
  }

  @Test
  void showsTheConversation() throws Exception {
    when(service.enabled()).thenReturn(true);
    when(service.questionsLeft()).thenReturn(12);
    when(service.conversation(OWNER, "XAUTUSD")).thenReturn(List.of(ANSWERED));

    mvc.perform(get("/api/v1/insights/questions").param("symbol", "XAUTUSD").principal(ME))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.questionsLeft").value(12))
        .andExpect(jsonPath("$.maxLength").value(300))
        .andExpect(jsonPath("$.conversation[0].question").value("Why?"));
  }

  @Test
  void anotherAccountIsRefusedAndSpendsNothing() throws Exception {
    Principal other = () -> UUID.randomUUID().toString();

    mvc.perform(question("UTC").principal(other)).andExpect(status().isForbidden());

    verifyNoInteractions(service);
  }

  /** A question as the page sends it. */
  private static MockHttpServletRequestBuilder question(String zone) {
    return post("/api/v1/insights/questions")
        .principal(ME)
        .contentType(MediaType.APPLICATION_JSON)
        .content(
            "{\"symbol\":\"XAUTUSD\",\"question\":\"Why?\",\"timeZone\":\"%s\"}".formatted(zone));
  }
}
