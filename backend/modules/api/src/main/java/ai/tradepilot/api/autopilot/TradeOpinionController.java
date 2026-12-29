package ai.tradepilot.api.autopilot;

import ai.tradepilot.api.insights.OwnerOnly;
import ai.tradepilot.common.exchange.ExchangeOwner;
import ai.tradepilot.signal.tradeopinion.TradeOpinion;
import ai.tradepilot.signal.tradeopinion.TradeOpinionRepository;
import ai.tradepilot.signal.tradeopinion.TradeOpinionService;
import java.security.Principal;
import java.util.UUID;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The AI's opinion on trades that a fixed rule took (ADR-0175). Only for the exchange owner, whose
 * trades they are.
 */
@RestController
@RequestMapping("/api/v1/autopilot")
public class TradeOpinionController {

  private final TradeOpinionRepository opinions;
  private final TradeOpinionService service;
  private final ExchangeOwner owner;

  /**
   * @param opinions stored opinions
   * @param service tells whether one is still to come
   * @param owner the only account allowed here
   */
  public TradeOpinionController(
      TradeOpinionRepository opinions, TradeOpinionService service, ExchangeOwner owner) {
    this.opinions = opinions;
    this.service = service;
    this.owner = owner;
  }

  /**
   * The opinion on the trade made from a decision. By decision, because AI Insights knows only
   * that.
   *
   * @param decisionId the decision behind the trade
   * @param principal the signed-in account, which must be the exchange owner
   * @return the opinion; every field is empty for a trade the AI is not asked about
   */
  @GetMapping("/trade-opinions/{decisionId}")
  public TradeOpinionView opinion(@PathVariable long decisionId, Principal principal) {
    OwnerOnly.require(owner, principal);
    UUID user = owner.id().orElseThrow();
    // Asked first: an opinion stored in between then shows as given and not as never asked.
    boolean waiting = service.waiting(user, decisionId);
    TradeOpinion opinion = opinions.find(user, decisionId).orElse(null);
    return TradeOpinionView.from(
        opinion, waiting && (opinion == null || !opinion.notes().written()));
  }
}
