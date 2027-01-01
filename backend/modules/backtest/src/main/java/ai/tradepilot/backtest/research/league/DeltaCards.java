package ai.tradepilot.backtest.research.league;

import ai.tradepilot.backtest.research.search.CandidateResult;
import ai.tradepilot.backtest.research.search.PlaybookResult;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.strategy.AdoptedStrategy;
import ai.tradepilot.common.strategy.PlaybookRegime;
import ai.tradepilot.common.strategy.SetupFamily;
import ai.tradepilot.common.strategy.SetupWords;
import ai.tradepilot.common.strategy.StrategyNickname;
import ai.tradepilot.workshop.StrategyCard;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;

/**
 * Turns a Bitcoin or gold strategy, or a whole playbook, into a league card and back. A card keeps
 * the id and so the name the strategy has on every other screen.
 */
final class DeltaCards {

  private static final Map<SetupFamily, String> KINDS =
      Map.of(
          SetupFamily.TREND_PULLBACK, "Pullback in a trend",
          SetupFamily.BREAKOUT, "Breakout",
          SetupFamily.EMA_CROSS, "Trend turn",
          SetupFamily.MEAN_REVERSION, "Bounce from an extreme",
          SetupFamily.SWEEP_RECLAIM, "Failed stop hunt",
          SetupFamily.TREND_DIP, "Shallow dip in a trend");

  private DeltaCards() {}

  /** A card of a strategy a search found. */
  static StrategyCard card(CandidateResult c) {
    return card(List.of(strategy(c, null)));
  }

  /** A card of a playbook a search found. */
  static StrategyCard card(PlaybookResult playbook) {
    return card(playbook.parts().stream().map(p -> strategy(p, playbook.id())).toList());
  }

  /** A card of what is in use in one place: one strategy or the parts of a playbook. */
  static StrategyCard card(List<AdoptedStrategy> parts) {
    AdoptedStrategy first = parts.getFirst();
    boolean playbook = first.isPlaybookPart();
    Map<String, String> spec = new TreeMap<>();
    for (int i = 0; i < parts.size(); i++) {
      write(parts.get(i), i + ".", spec);
    }
    return new StrategyCard(
        playbook ? first.playbookId() : first.candidateId(),
        first.symbol(),
        first.style(),
        StrategyNickname.of(first),
        playbook ? "Playbook" : KINDS.get(first.family()),
        first.timeframe().code(),
        parts.stream().map(DeltaCards::entry).collect(Collectors.joining(" ")),
        parts.stream().map(DeltaCards::exit).distinct().collect(Collectors.joining(" ")),
        spec);
  }

  /** The strategies of a card, ready to be replayed. */
  static List<AdoptedStrategy> parts(StrategyCard card) {
    List<AdoptedStrategy> parts = new ArrayList<>();
    for (int i = 0; card.spec().containsKey(i + ".family"); i++) {
      parts.add(read(card, i + "."));
    }
    return parts;
  }

  /** The rules of a find, in the form a replay takes. */
  private static AdoptedStrategy strategy(CandidateResult c, String playbookId) {
    PlaybookRegime regime = playbookId == null ? null : c.regime();
    return new AdoptedStrategy(
        0,
        c.symbol(),
        c.style(),
        c.family(),
        Timeframe.fromCode(c.timeframe()),
        c.params(),
        BigDecimal.valueOf(c.stopPoints()).stripTrailingZeros(),
        BigDecimal.valueOf(c.targetPoints()).stripTrailingZeros(),
        BigDecimal.valueOf(c.breakEvenAtR()).stripTrailingZeros(),
        c.timeStopBars(),
        c.id(),
        Instant.EPOCH,
        regime,
        c.withTrendOnly(),
        regime == null ? null : playbookId);
  }

  private static void write(AdoptedStrategy a, String part, Map<String, String> spec) {
    spec.put(part + "family", a.family().name());
    spec.put(
        part + "params",
        new TreeMap<>(a.params())
            .entrySet().stream()
                .map(e -> e.getKey() + "=" + e.getValue())
                .collect(Collectors.joining(",")));
    spec.put(part + "stop", a.stopPoints().toPlainString());
    spec.put(part + "target", a.targetPoints().toPlainString());
    spec.put(part + "breakEven", a.breakEvenAtR().toPlainString());
    spec.put(part + "candles", String.valueOf(a.timeStopBars()));
    spec.put(part + "withTrendOnly", String.valueOf(a.withTrendOnly()));
    if (a.isPlaybookPart()) {
      spec.put(part + "regime", a.regime().name());
    }
  }

  private static AdoptedStrategy read(StrategyCard card, String part) {
    Map<String, String> spec = card.spec();
    String params = spec.get(part + "params");
    String regime = spec.get(part + "regime");
    TradingStyle style = card.type();
    return new AdoptedStrategy(
        0,
        card.market(),
        style,
        SetupFamily.valueOf(spec.get(part + "family")),
        Timeframe.fromCode(card.candle()),
        params.isEmpty()
            ? Map.of()
            : Arrays.stream(params.split(","))
                .map(v -> v.split("="))
                .collect(Collectors.toMap(v -> v[0], v -> Integer.valueOf(v[1]))),
        new BigDecimal(spec.get(part + "stop")),
        new BigDecimal(spec.get(part + "target")),
        new BigDecimal(spec.get(part + "breakEven")),
        Integer.parseInt(spec.get(part + "candles")),
        card.id(),
        Instant.EPOCH,
        regime == null ? null : PlaybookRegime.valueOf(regime),
        Boolean.parseBoolean(spec.get(part + "withTrendOnly")),
        regime == null ? null : card.id());
  }

  /** When a part trades, in plain words. */
  private static String entry(AdoptedStrategy a) {
    String when =
        !a.isPlaybookPart()
            ? ""
            : a.regime() == PlaybookRegime.TRENDING ? "While trending: " : "While sideways: ";
    return when + SetupWords.of(a.family(), a.params());
  }

  /** When a part closes, in plain words. */
  private static String exit(AdoptedStrategy a) {
    return "Stop %s points, target %s points, closes after %d candles at the latest."
        .formatted(
            a.stopPoints().toPlainString(), a.targetPoints().toPlainString(), a.timeStopBars());
  }
}
