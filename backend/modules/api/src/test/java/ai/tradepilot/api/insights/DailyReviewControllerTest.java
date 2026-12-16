package ai.tradepilot.api.insights;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.common.exchange.ExchangeOwner;
import ai.tradepilot.signal.review.DailyReview;
import ai.tradepilot.signal.review.DailyReviewService;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Web-layer tests of {@link DailyReviewController} with a mocked service. */
class DailyReviewControllerTest {

  private static final java.util.UUID OWNER = java.util.UUID.randomUUID();
  private static final java.security.Principal ME = () -> OWNER.toString();

  static final LocalDate DAY = LocalDate.of(2026, 12, 11);
  static final Instant AT = Instant.parse("2026-12-12T01:00:00Z");

  private final DailyReviewService service = mock(DailyReviewService.class);
  private final MockMvc mvc =
      MockMvcBuilders.standaloneSetup(new DailyReviewController(service, ExchangeOwner.of(OWNER)))
          .build();

  @Test
  void showsTheNewestReview() throws Exception {
    when(service.find(null)).thenReturn(Optional.of(review()));

    mvc.perform(get("/api/v1/insights/daily-review").principal(ME))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.reviewDate").value("2026-12-11"))
        .andExpect(jsonPath("$.netPoints").value("4.5"))
        .andExpect(jsonPath("$.lessons[0]").value("Longs above 3,700 worked."))
        .andExpect(jsonPath("$.lessonsByAi").value(true))
        .andExpect(jsonPath("$.facts").doesNotExist());
  }

  @Test
  void aMissingReviewIsNotFound() throws Exception {
    when(service.find(DAY)).thenReturn(Optional.empty());

    mvc.perform(get("/api/v1/insights/daily-review?date=2026-12-11").principal(ME))
        .andExpect(status().isNotFound());
  }

  @Test
  void runsYesterdaysReviewByHandButNotToday() throws Exception {
    when(service.yesterday()).thenReturn(DAY);
    when(service.review(DAY)).thenReturn(review());

    mvc.perform(post("/api/v1/insights/daily-review/run").principal(ME))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.calls").value(2));
    mvc.perform(post("/api/v1/insights/daily-review/run?date=2026-12-12").principal(ME))
        .andExpect(status().isBadRequest());
    verify(service, never()).review(LocalDate.of(2026, 12, 12));
  }

  private static DailyReview review() {
    return new DailyReview(
        7L,
        DAY,
        "Asia/Kolkata",
        AT,
        AT,
        2,
        1,
        1,
        new BigDecimal("4.50"),
        "A mixed day.",
        List.of("Longs above 3,700 worked."),
        true,
        "Yesterday (Fri Dec 11): 2 calls",
        "facts",
        "claude-opus-5-5",
        100,
        10,
        AT);
  }

  @Test
  void anotherAccountIsRefused() throws Exception {
    java.security.Principal other = () -> java.util.UUID.randomUUID().toString();
    mvc.perform(get("/api/v1/insights/daily-review").principal(other))
        .andExpect(status().isForbidden());
  }
}
