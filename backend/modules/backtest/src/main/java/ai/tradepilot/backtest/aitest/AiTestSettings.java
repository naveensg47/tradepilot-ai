package ai.tradepilot.backtest.aitest;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Settings of the past-market test of the AI (ADR-0137), under {@code tradepilot.ai-test}.
 *
 * @param enabled whether tests can be started
 * @param cleanFrom per model, the first day after its training data ends; a model that is not
 *     listed cannot be tested, because it may remember the prices
 * @param sizes how many past moments a test may ask about
 * @param minGap smallest time between two moments of one market, so forecasts never overlap
 * @param groupSize most questions sent together
 * @param groupsAtOnce most groups waiting for answers at the same time
 * @param liveReserve today's remaining live reads times this stay untouched
 * @param estimatedDollarsPerRead expected cost of one answer until real ones are known
 * @param maxHold longest a followed trade is held
 * @param randomEntries random entries each trade is compared with
 * @param randomWithin how far from the moment those random entries may lie
 */
@ConfigurationProperties("tradepilot.ai-test")
public record AiTestSettings(
    @DefaultValue("true") boolean enabled,
    Map<String, LocalDate> cleanFrom,
    @DefaultValue("50,100,200,400") List<Integer> sizes,
    @DefaultValue("4h") Duration minGap,
    @DefaultValue("20") int groupSize,
    @DefaultValue("3") int groupsAtOnce,
    @DefaultValue("1.25") BigDecimal liveReserve,
    @DefaultValue("0.04") BigDecimal estimatedDollarsPerRead,
    @DefaultValue("48h") Duration maxHold,
    @DefaultValue("40") int randomEntries,
    @DefaultValue("3d") Duration randomWithin) {

  /** Copies the collections and rejects limits that make no sense. */
  public AiTestSettings {
    cleanFrom = cleanFrom == null ? Map.of() : Map.copyOf(cleanFrom);
    sizes = List.copyOf(sizes);
    if (sizes.isEmpty() || sizes.stream().anyMatch(n -> n < 1)) {
      throw new IllegalArgumentException("ai-test.sizes must hold positive numbers");
    }
    if (groupSize < 1 || groupsAtOnce < 1 || randomEntries < 1) {
      throw new IllegalArgumentException(
          "ai-test group-size, groups-at-once and random-entries must be at least 1");
    }
    if (liveReserve.compareTo(BigDecimal.ONE) < 0) {
      throw new IllegalArgumentException("ai-test.live-reserve must be at least 1");
    }
  }

  /**
   * The first day a model can be tested on.
   *
   * @param model model id
   * @return the day, or empty when the end of its training data is not configured
   */
  public Optional<LocalDate> cleanFrom(String model) {
    return Optional.ofNullable(cleanFrom.get(model));
  }

  /**
   * The defaults, for tests.
   *
   * @return settings as in {@code application.yml}
   */
  public static AiTestSettings defaults() {
    return new AiTestSettings(
        true,
        Map.of("claude-opus-5-5", LocalDate.of(2026, 7, 1)),
        List.of(50, 100, 200, 400),
        Duration.ofHours(4),
        20,
        3,
        new BigDecimal("1.25"),
        new BigDecimal("0.04"),
        Duration.ofHours(48),
        40,
        Duration.ofDays(3));
  }
}
