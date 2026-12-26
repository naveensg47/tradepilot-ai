package ai.tradepilot.backtest.research.health;

import ai.tradepilot.analysis.setup.Bars;
import ai.tradepilot.analysis.setup.IndicatorCache;
import ai.tradepilot.analysis.setup.SetupRules;
import ai.tradepilot.backtest.research.adopt.AdoptedStrategyRepository;
import ai.tradepilot.backtest.research.adopt.AdoptionActor;
import ai.tradepilot.backtest.research.adopt.AdoptionService;
import ai.tradepilot.backtest.research.engine.ExitPlan;
import ai.tradepilot.backtest.research.engine.FastSimulator;
import ai.tradepilot.backtest.research.engine.SimulatedTrade;
import ai.tradepilot.backtest.research.engine.SliceStats;
import ai.tradepilot.backtest.research.regime.RegimeLabels;
import ai.tradepilot.backtest.research.search.CandidateResult;
import ai.tradepilot.backtest.research.search.PlaybookResult;
import ai.tradepilot.backtest.research.search.ResearchInputs;
import ai.tradepilot.backtest.research.search.SearchBusyException;
import ai.tradepilot.backtest.research.search.SearchRequest;
import ai.tradepilot.backtest.research.search.StrategySearch;
import ai.tradepilot.backtest.research.search.StrategySearchRun;
import ai.tradepilot.backtest.research.search.StrategySearchService;
import ai.tradepilot.backtest.research.search.Verdict;
import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.strategy.AdoptedStrategy;
import ai.tradepilot.common.strategy.StrategyNickname;
import ai.tradepilot.risk.discipline.DisciplineSettings;
import ai.tradepilot.signal.basis.StrategyName;
import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/**
 * Keeps adopted strategies honest (ADR-0067). Every morning it replays each adopted strategy (or
 * each part of an adopted playbook) on the last {@code days} of real-market candles, with the same
 * costs and account limits as the search, and judges it with {@link HealthJudge}.
 *
 * <p>When a strategy is weakening or broken it runs a focused search (the same instrument and
 * style, the last {@code searchYears} of history) and, if a strategy or playbook there passed every
 * check and has done better lately, adopts it in place of the old one. A broken strategy with no
 * replacement is stopped, so the AI reads the market alone again rather than trading rules that
 * stopped working. With {@code autoAdapt} off it only suggests. Never calls the AI.
 */
@Service
public class StrategyHealthService {

  private static final Logger log = LoggerFactory.getLogger(StrategyHealthService.class);

  /** A replacement must beat the old strategy's last 90 days by this much a trade. */
  static final double MIN_IMPROVEMENT_R = 0.05;

  private final AtomicBoolean running = new AtomicBoolean();

  private final AdoptedStrategyRepository adopted;
  private final AdoptionService adoption;
  private final StrategySearchService searches;
  private final ResearchInputs inputs;
  private final StrategyHealthRepository checks;
  private final HealthSettings settings;
  private final Clock clock;

  /**
   * @param adopted adoptions in use and what justified them
   * @param adoption adopts and retires
   * @param searches runs a focused search for a replacement
   * @param inputs candles, labels, costs and limits for the replay
   * @param checks stored checks
   * @param settings schedule and limits
   * @param clock time source
   */
  public StrategyHealthService(
      AdoptedStrategyRepository adopted,
      AdoptionService adoption,
      StrategySearchService searches,
      ResearchInputs inputs,
      StrategyHealthRepository checks,
      HealthSettings settings,
      Clock clock) {
    this.adopted = adopted;
    this.adoption = adoption;
    this.searches = searches;
    this.inputs = inputs;
    this.checks = checks;
    this.settings = settings;
    this.clock = clock;
  }

  /** Each morning, after the nightly review: checks every account with adopted strategies. */
  @Scheduled(
      cron = "${tradepilot.research.health.cron:0 0 7 * * *}",
      zone = "${tradepilot.research.health.zone:Asia/Kolkata}")
  public void daily() {
    if (!settings.enabled()) {
      return;
    }
    for (UUID userId : adopted.usersWithActive()) {
      try {
        check(userId);
      } catch (RuntimeException e) {
        log.error("Strategy health check failed for one account", e);
      }
    }
  }

  /**
   * Checks every adopted strategy of one account now, and adapts as the settings allow.
   *
   * @param userId owner
   * @return the checks made, one per adoption
   * @throws IllegalStateException when a check is already running
   */
  public List<StrategyHealth> check(UUID userId) {
    if (!running.compareAndSet(false, true)) {
      throw new IllegalStateException("A strategy health check is already running.");
    }
    try {
      Map<String, List<AdoptedStrategy>> groups = new LinkedHashMap<>();
      for (AdoptedStrategy a : adopted.active(userId)) {
        groups.computeIfAbsent(a.symbol() + "|" + a.style(), k -> new ArrayList<>()).add(a);
      }
      List<StrategyHealth> out = new ArrayList<>();
      DisciplineSettings limits = inputs.limits(userId);
      for (List<AdoptedStrategy> group : groups.values()) {
        out.addAll(checkGroup(userId, group, limits));
      }
      log.info(
          "Strategy health check: {} adoption(s), {} needing action",
          out.size(),
          out.stream().filter(h -> h.status().needsAction()).count());
      return out;
    } finally {
      running.set(false);
    }
  }

  /**
   * The newest check of each adoption in use, and the newest checks that did something.
   *
   * @param userId owner
   * @return overview
   */
  public Overview overview(UUID userId) {
    return new Overview(
        checks.latestOfActive(userId), checks.recentActions(userId, 20), settings.autoAdapt());
  }

  /**
   * What the screen shows.
   *
   * @param latest newest check of each adoption in use
   * @param actions newest checks that replaced, retired or suggested
   * @param autoAdapt whether the app adapts on its own
   */
  public record Overview(
      List<StrategyHealth> latest, List<StrategyHealth> actions, boolean autoAdapt) {}

  /** One strategy, or the parts of one playbook (one instrument and style). */
  private List<StrategyHealth> checkGroup(
      UUID userId, List<AdoptedStrategy> group, DisciplineSettings limits) {
    Instant now = clock.instant();
    AdoptedStrategy first = group.getFirst();
    List<StrategyHealth> parts = new ArrayList<>();
    HealthStatus worst = HealthStatus.HEALTHY;
    double worstAvg = Double.MAX_VALUE;
    for (AdoptedStrategy a : group) {
      Optional<CandidateResult> why = adopted.justification(userId, a.id());
      Double expectedAvg = why.map(c -> c.unseen().avgR()).orElse(null);
      Double expectedDd =
          why.map(CandidateResult::robustness).map(r -> r.worstLikelyDrawdownR()).orElse(null);
      Replayed r = replay(a, limits, now);
      HealthJudge.Judgement j =
          HealthJudge.judge(r.last30(), r.last90(), expectedAvg, expectedDd, settings.minTrades());
      log.info("Strategy health {} {} ({}): {}", a.symbol(), a.style(), describe(a), j.reason());
      worst = worst.worse(j.status());
      if (j.status() != HealthStatus.QUIET) {
        worstAvg = Math.min(worstAvg, r.last90().avgR());
      }
      parts.add(
          new StrategyHealth(
              0,
              a.id(),
              a.symbol(),
              a.style(),
              now,
              j.status(),
              HealthAction.NONE,
              new HealthReport(
                  describe(a), r.last30(), r.last90(), expectedAvg, expectedDd, j.reason(), null),
              null,
              null));
    }
    Adaptation adaptation =
        worst.needsAction()
            ? adapt(userId, first.symbol(), first.style(), first.id(), worst, worstAvg)
            : Adaptation.NOTHING;
    List<StrategyHealth> stored = new ArrayList<>();
    for (StrategyHealth h : parts) {
      StrategyHealth done =
          new StrategyHealth(
              0,
              h.adoptedStrategyId(),
              h.symbol(),
              h.style(),
              h.checkedAt(),
              h.status(),
              adaptation.action(),
              adaptation.outcome() == null
                  ? h.report()
                  : h.report().withOutcome(adaptation.outcome()),
              adaptation.replacementId(),
              adaptation.searchId());
      long id = checks.save(userId, done);
      stored.add(
          new StrategyHealth(
              id,
              done.adoptedStrategyId(),
              done.symbol(),
              done.style(),
              done.checkedAt(),
              done.status(),
              done.action(),
              done.report(),
              done.replacementId(),
              done.searchId()));
    }
    return stored;
  }

  /**
   * What was done about a weakening or broken strategy.
   *
   * @param action what was done
   * @param outcome one plain sentence, or {@code null}
   * @param replacementId the new adoption, or {@code null}
   * @param searchId the focused search, or {@code null}
   */
  record Adaptation(HealthAction action, String outcome, Long replacementId, Long searchId) {
    static final Adaptation NOTHING = new Adaptation(HealthAction.NONE, null, null, null);
  }

  /** Looks for a replacement and adopts it, stops a broken strategy, or only suggests. */
  private Adaptation adapt(
      UUID userId,
      String symbol,
      TradingStyle style,
      long adoptionId,
      HealthStatus status,
      double lastAvgR) {
    StrategySearchRun search;
    try {
      search =
          searches.runNow(
              userId, new SearchRequest(List.of(symbol), settings.searchYears(), List.of(style)));
    } catch (SearchBusyException e) {
      return new Adaptation(
          HealthAction.NONE,
          "A strategy search was already running, so no replacement was looked for today.",
          null,
          null);
    }
    Optional<Pick> pick = search.result() == null ? Optional.empty() : best(search, lastAvgR);
    if (adoption.chosenByTrader(userId, adoptionId)) {
      log.info("Strategy health: {} {} was picked by the trader; only suggesting", symbol, style);
      return new Adaptation(
          HealthAction.SUGGESTED,
          pick.map(p ->
                  "You picked this strategy yourself, so it was not switched. A better one"
                      + " passed every check: "
                      + p.summary()
                      + ". Adopt it from the search if you want it.")
              .orElse(
                  "You picked this strategy yourself, so it keeps running although it looks "
                      + status.name().toLowerCase(Locale.ROOT)
                      + ". Stop it in the app if you agree."),
          null,
          search.id());
    }
    if (pick.isPresent()) {
      Pick p = pick.get();
      if (!settings.autoAdapt()) {
        return new Adaptation(
            HealthAction.SUGGESTED,
            "A better strategy passed every check: " + p.summary() + ". Adopt it from the search.",
            null,
            search.id());
      }
      String why =
          "Daily health check: the strategy in use was "
              + status.name().toLowerCase(Locale.ROOT)
              + " and this one passed every check: "
              + p.summary()
              + ".";
      long newId =
          p.playbookId() != null
              ? adoption
                  .adoptPlaybook(
                      userId, search.id(), p.playbookId(), AdoptionActor.HEALTH_CHECK, why)
                  .getFirst()
                  .id()
              : adoption
                  .adopt(userId, search.id(), p.candidateId(), AdoptionActor.HEALTH_CHECK, why)
                  .id();
      log.info("Strategy health: {} {} replaced by {}", symbol, style, p.summary());
      return new Adaptation(
          HealthAction.REPLACED, "Replaced by " + p.summary() + ".", newId, search.id());
    }
    if (status == HealthStatus.BROKEN && settings.autoAdapt()) {
      adoption.retire(
          userId,
          adoptionId,
          AdoptionActor.HEALTH_CHECK,
          "Daily health check: broken, and no strategy passed every check on the newest months.");
      log.info("Strategy health: {} {} stopped; no strategy passed every check", symbol, style);
      return new Adaptation(
          HealthAction.RETIRED,
          "Stopped: no strategy passed every check on the newest months, so this slot is"
              + " empty now. The AI keeps reading the market as before.",
          null,
          search.id());
    }
    return new Adaptation(
        HealthAction.NONE,
        "Kept for now: no strategy passed every check and did better lately.",
        null,
        search.id());
  }

  /**
   * A replacement found by a focused search.
   *
   * @param candidateId the strategy's id, for a single strategy
   * @param playbookId the playbook's id, for a playbook
   * @param score unseen result per trade times the square root of the trade count
   * @param summary plain description
   */
  record Pick(String candidateId, String playbookId, double score, String summary) {}

  /**
   * The best strategy or playbook of the search that passed every check and did better than the old
   * one over the last 90 days.
   */
  static Optional<Pick> best(StrategySearchRun search, double lastAvgR) {
    List<Pick> picks = new ArrayList<>();
    for (CandidateResult c : search.result().candidates()) {
      if (c.verdict() == Verdict.HELD_UP
          && c.recent().trades() >= 3
          && c.recent().avgR() > lastAvgR + MIN_IMPROVEMENT_R) {
        picks.add(
            new Pick(
                c.id(),
                null,
                score(c.unseen().avgR(), c.unseen().trades()),
                "%s (%s on %s candles, stop %s, target %s; %+.2fR a trade on unseen months)"
                    .formatted(
                        StrategyNickname.of(c.style(), c.id()),
                        StrategyName.of(c.family()).name().toLowerCase(Locale.ROOT),
                        c.timeframe(),
                        plain(c.stopPoints()),
                        plain(c.targetPoints()),
                        c.unseen().avgR())));
      }
    }
    List<PlaybookResult> playbooks =
        search.result().playbooks() == null ? List.of() : search.result().playbooks();
    for (PlaybookResult p : playbooks) {
      if (p.verdict() == Verdict.HELD_UP
          && p.recent().trades() >= 3
          && p.recent().avgR() > lastAvgR + MIN_IMPROVEMENT_R) {
        picks.add(
            new Pick(
                null,
                p.id(),
                score(p.unseen().avgR(), p.unseen().trades()),
                "%s (playbook on %s candles; %+.2fR a trade on unseen months)"
                    .formatted(
                        StrategyNickname.of(p.style(), p.id()), p.timeframe(), p.unseen().avgR())));
      }
    }
    return picks.stream().max(Comparator.comparingDouble(Pick::score));
  }

  private static double score(double avgR, int trades) {
    return avgR * Math.sqrt(Math.max(1, trades));
  }

  /**
   * Fresh results of one adoption.
   *
   * @param last30 last 30 days
   * @param last90 last {@code days} days
   */
  record Replayed(SliceStats last30, SliceStats last90) {}

  /** Replays one adoption on the newest candles with full costs and the account's limits. */
  private Replayed replay(AdoptedStrategy a, DisciplineSettings limits, Instant now) {
    Consumer<String> quiet = line -> log.debug("Strategy health: {}", line);
    int days = settings.days();
    inputs.ensureHistory(a.symbol(), a.timeframe(), days, quiet);
    ResearchInputs.Labelled history = inputs.labelled(a.symbol(), a.timeframe(), days, quiet);
    Bars bars = history.bars();
    double riskPct = limits.riskPct().doubleValue();
    long to = now.getEpochSecond() + 1;
    if (bars.size() <= StrategySearch.WARM_UP) {
      SliceStats none = SliceStats.of(List.of(), 0, to, riskPct);
      return new Replayed(none, none);
    }
    IndicatorCache ind = new IndicatorCache(bars);
    byte[] raw = SetupRules.signals(a.family(), a.params(), ind);
    byte[] signals =
        a.isPlaybookPart()
            ? RegimeLabels.mask(raw, history.labels(), a.regime(), a.withTrendOnly(), (byte) 1)
            : RegimeLabels.calmOnly(raw, history.labels());
    ExitPlan exit =
        new ExitPlan(
            a.stopPoints().doubleValue(),
            a.targetPoints().doubleValue(),
            a.breakEvenAtR().doubleValue(),
            a.timeStopBars());
    List<SimulatedTrade> trades =
        FastSimulator.run(
            bars,
            signals,
            new ExitPlan[] {exit},
            inputs.costs(a.symbol(), days, quiet),
            inputs.rules(a.symbol(), limits),
            StrategySearch.WARM_UP,
            ind.atr());
    long from90 = now.minus(days, ChronoUnit.DAYS).getEpochSecond();
    long from30 = now.minus(30, ChronoUnit.DAYS).getEpochSecond();
    return new Replayed(
        SliceStats.of(trades, from30, to, riskPct), SliceStats.of(trades, from90, to, riskPct));
  }

  /**
   * The strategy's name and rules in short, for example "Copper Bison: breakout on 1h candles, stop
   * 35, target 40".
   */
  static String describe(AdoptedStrategy a) {
    return "%s: %s on %s candles, stop %s, target %s%s"
        .formatted(
            StrategyNickname.of(a),
            StrategyName.of(a.family()).name().toLowerCase(Locale.ROOT),
            a.timeframe().code(),
            a.stopPoints().stripTrailingZeros().toPlainString(),
            a.targetPoints().stripTrailingZeros().toPlainString(),
            a.regime() == null ? "" : " (" + a.regime().name().toLowerCase() + " markets)");
  }

  private static String plain(double v) {
    return java.math.BigDecimal.valueOf(v).stripTrailingZeros().toPlainString();
  }
}
