package ai.tradepilot.workshop;

import static ai.tradepilot.workshop.MemoryWorkshop.card;
import static ai.tradepilot.workshop.MemoryWorkshop.finding;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import ai.tradepilot.common.domain.TradingStyle;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.Test;

/** Picking and stopping strategies through {@link StrategyShelf}. */
class StrategyShelfTest {

  private final MemoryWorkshop workshop = new MemoryWorkshop();
  private final StrategyShelf shelf =
      new StrategyShelf(workshop, workshop, workshop, Clock.fixed(Instant.EPOCH, ZoneOffset.UTC));

  @Test
  void usesAFindUntilItIsReplacedOrStopped() {
    StrategyCard first = card("A");
    StrategyCard second = card("B");
    workshop.found(finding(first, Verdict.PROMISING), finding(second, Verdict.HELD_UP));
    assertThat(shelf.inUse("test", "NIFTY50", TradingStyle.SCALP)).isEmpty();

    assertThat(shelf.adopt("test", first.id())).contains(first);
    assertThat(shelf.adopt("test", second.id())).contains(second);
    Adoption used = shelf.inUse("test", "NIFTY50", TradingStyle.SCALP).orElseThrow();
    assertThat(used.card()).isEqualTo(second);
    assertThat(used.pastTest()).startsWith("Passed every check. On prices it was not chosen on it");
    assertThat(shelf.inUse("test", "NIFTY50", TradingStyle.SWING)).isEmpty();
    assertThat(shelf.history("test")).hasSize(2);

    assertThat(shelf.stop("test", "NIFTY50", TradingStyle.SCALP)).isTrue();
    assertThat(shelf.inUse("test", "NIFTY50", TradingStyle.SCALP)).isEmpty();
  }

  @Test
  void refusesAStrategyThatLostAndKnowsLeagueMembers() {
    StrategyCard lost = card("Lost");
    workshop.found(finding(lost, Verdict.FAILED));
    assertThatThrownBy(() -> shelf.adopt("test", lost.id()))
        .isInstanceOf(IllegalStateException.class);
    assertThat(shelf.adopt("test", "nobody")).isEmpty();

    StrategyCard member = card("Member");
    workshop.join("test", member, Instant.EPOCH);
    assertThat(shelf.adopt("test", member.id())).contains(member);
  }
}
