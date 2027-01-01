package ai.tradepilot.api.workshop;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.workshop.Adoption;
import ai.tradepilot.workshop.League;
import ai.tradepilot.workshop.LeagueMember;
import ai.tradepilot.workshop.SearchReport;
import ai.tradepilot.workshop.SearchRun;
import ai.tradepilot.workshop.Slice;
import ai.tradepilot.workshop.StrategyAccount;
import ai.tradepilot.workshop.StrategyAccounts;
import ai.tradepilot.workshop.StrategyCard;
import ai.tradepilot.workshop.StrategyFinder;
import ai.tradepilot.workshop.StrategyShelf;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

/** Web-layer test of {@link StrategyWorkshopController}. */
class StrategyWorkshopControllerTest {

  private static final Instant NOW = Instant.parse("2027-01-04T10:30:00Z");
  private static final StrategyCard RULE = card("Rule");
  private static final StrategyCard PICK = card("Pick");

  private final StrategyAccount zerodha = mock(StrategyAccount.class);
  private final StrategyAccount delta = mock(StrategyAccount.class);
  private final StrategyShelf shelf = mock(StrategyShelf.class);
  private final StrategyFinder finder = mock(StrategyFinder.class);
  private final League league = mock(League.class);
  private MockMvc web;

  @BeforeEach
  void setUp() {
    when(zerodha.key()).thenReturn("zerodha");
    when(zerodha.searches()).thenReturn(true);
    when(zerodha.markets()).thenReturn(List.of(new StrategyAccount.Market("NIFTY50", "Nifty 50")));
    when(zerodha.stake()).thenReturn(new StrategyAccount.Stake("INR", 200_000, 10_000));
    when(zerodha.builtIns()).thenReturn(List.of(new StrategyAccount.BuiltIn(RULE, "Uncertain.")));
    when(zerodha.regulars()).thenReturn(List.of(RULE, PICK));
    when(delta.key()).thenReturn("delta");
    when(shelf.inUse("zerodha", "NIFTY50", TradingStyle.SCALP))
        .thenReturn(Optional.of(new Adoption(1, "zerodha", PICK, "Promising.", NOW, null)));
    SearchReport report = new SearchReport(5616, NOW, NOW, List.of());
    SearchRun done = new SearchRun(1, "zerodha", SearchRun.Status.DONE, "Done", NOW, NOW, report);
    when(finder.newest("zerodha")).thenReturn(Optional.of(done));
    when(finder.newestDone("zerodha")).thenReturn(Optional.of(done));
    web =
        MockMvcBuilders.standaloneSetup(
                new StrategyWorkshopController(
                    new StrategyAccounts(List.of(zerodha, delta)), shelf, finder, league))
            .build();
  }

  @Test
  void showsEveryPlaceWithItsRuleAndThePickedStrategy() throws Exception {
    web.perform(get("/api/v1/accounts/zerodha/strategies"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.slots.length()").value(3))
        .andExpect(jsonPath("$.slots[0].type").value("SCALP"))
        .andExpect(jsonPath("$.slots[0].builtIn.pastTest").value("Uncertain."))
        .andExpect(jsonPath("$.slots[0].picked.card.kind").value("Pick"))
        .andExpect(jsonPath("$.slots[1].picked").isEmpty())
        .andExpect(jsonPath("$.search.status").value("DONE"))
        .andExpect(jsonPath("$.found.report.tried").value(5616));
  }

  @Test
  void startsOneSearchAtATime() throws Exception {
    when(finder.start(zerodha)).thenReturn(true, false);
    web.perform(post("/api/v1/accounts/zerodha/strategies/search"))
        .andExpect(status().isNoContent());
    web.perform(post("/api/v1/accounts/zerodha/strategies/search"))
        .andExpect(status().isConflict());
  }

  @Test
  void usesAndStopsAStrategy() throws Exception {
    when(shelf.adopt("zerodha", "good")).thenReturn(Optional.of(PICK));
    when(shelf.adopt("zerodha", "gone")).thenReturn(Optional.empty());
    when(shelf.adopt("zerodha", "lost")).thenThrow(new IllegalStateException("It lost."));
    String use = "/api/v1/accounts/zerodha/strategies/{id}/use";
    web.perform(put(use, "good"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.name").value(PICK.name()));
    web.perform(put(use, "gone")).andExpect(status().isNotFound());
    web.perform(put(use, "lost")).andExpect(status().isConflict());

    when(shelf.stop("zerodha", "NIFTY50", TradingStyle.SCALP)).thenReturn(true);
    web.perform(delete("/api/v1/accounts/zerodha/strategies/in-use/NIFTY50/SCALP"))
        .andExpect(status().isNoContent());
    web.perform(delete("/api/v1/accounts/zerodha/strategies/in-use/NIFTY50/SWING"))
        .andExpect(status().isNotFound());
  }

  @Test
  void showsTheLeagueAndWhoTradesNow() throws Exception {
    when(league.table(zerodha)).thenReturn(List.of(row(1, RULE), row(2, PICK)));
    web.perform(get("/api/v1/accounts/zerodha/league"))
        .andExpect(status().isOk())
        .andExpect(jsonPath("$.stake.start").value(200_000))
        .andExpect(jsonPath("$.rows[0].trading").value(false))
        .andExpect(jsonPath("$.rows[1].trading").value(true))
        .andExpect(jsonPath("$.rows[1].level").value("STARTING"));
  }

  @Test
  void deltaHasOnlyTheLeagueHere() throws Exception {
    web.perform(get("/api/v1/accounts/delta/strategies")).andExpect(status().isNotFound());
    web.perform(put("/api/v1/accounts/delta/strategies/good/use")).andExpect(status().isNotFound());
    web.perform(get("/api/v1/accounts/delta/league")).andExpect(status().isOk());
    web.perform(get("/api/v1/accounts/nobody/league")).andExpect(status().isNotFound());
  }

  private static League.Row row(long id, StrategyCard card) {
    return new League.Row(
        new LeagueMember(id, card, NOW, null, List.of()),
        League.Level.STARTING,
        Slice.of(List.of()),
        200_000,
        null,
        List.of());
  }

  private static StrategyCard card(String kind) {
    return StrategyCard.of(
        "NIFTY50", TradingStyle.SCALP, kind, "5m", "In.", "Out.", Map.of("kind", kind));
  }
}
