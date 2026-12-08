package ai.tradepilot.risk.discipline;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Changes an account's discipline limits under the rule "tighten now, loosen tomorrow" (ADR-0014):
 *
 * <ul>
 *   <li>a stricter value applies at once, and withdraws any waiting looser value for that limit;
 *   <li>a looser value is stored as pending and applies at the next daily reset (00:00);
 *   <li>asking for the value already in force withdraws a waiting change.
 * </ul>
 *
 * <p>There is no way to apply a loosening early: not a flag, not an admin path.
 */
@Service
public class DisciplineSettingsService {

  private static final Logger log = LoggerFactory.getLogger(DisciplineSettingsService.class);

  private final DisciplineEngine engine;
  private final DisciplineRepository repository;
  private final DisciplineProperties properties;
  private final Clock clock;

  /**
   * @param engine loads profiles and applies due changes
   * @param repository profiles, pending changes and events
   * @param properties reset zone
   * @param clock time source
   */
  public DisciplineSettingsService(
      DisciplineEngine engine,
      DisciplineRepository repository,
      DisciplineProperties properties,
      Clock clock) {
    this.engine = engine;
    this.repository = repository;
    this.properties = properties;
    this.clock = clock;
  }

  /**
   * Returns the limits in force and the waiting changes.
   *
   * @param userId account owner
   * @return the current settings, nothing tightened, and every pending change
   */
  public SettingsChangeResult view(UUID userId) {
    DisciplineProfile profile = engine.profile(userId);
    return new SettingsChangeResult(profile.settings(), List.of(), repository.findPending(userId));
  }

  /**
   * Requests new values for some limits.
   *
   * @param userId account owner
   * @param requested new values; settings left out are unchanged
   * @return what applied now and what waits for the reset
   * @throws IllegalArgumentException when a value is out of range; nothing is changed then
   */
  @Transactional
  public SettingsChangeResult update(UUID userId, Map<DisciplineSetting, BigDecimal> requested) {
    requested.forEach((setting, value) -> setting.validate(value));
    DisciplineProfile profile = engine.profile(userId);
    Instant now = clock.instant();
    Instant nextReset = DailyReset.next(now, properties.resetZone());
    List<PendingSettingChange> waiting = repository.findPending(userId);
    List<DisciplineSetting> tightened = new ArrayList<>();

    for (Map.Entry<DisciplineSetting, BigDecimal> e : requested.entrySet()) {
      DisciplineSetting setting = e.getKey();
      BigDecimal value = e.getValue();
      BigDecimal current = profile.settings().get(setting);
      PendingSettingChange existing =
          waiting.stream().filter(p -> p.setting() == setting).findFirst().orElse(null);

      if (value.compareTo(current) == 0) {
        if (existing != null) {
          cancel(userId, existing, "withdrawn", now);
        }
      } else if (setting.isTightening(current, value)) {
        if (existing != null) {
          cancel(userId, existing, "replaced by a stricter value", now);
        }
        repository.updateSetting(userId, setting, value, now);
        repository.append(
            DisciplineEngine.event(
                userId,
                DisciplineEventType.SETTING_TIGHTENED,
                setting.key(),
                "%s tightened from %s to %s"
                    .formatted(setting.label(), current.toPlainString(), value.toPlainString()),
                now));
        tightened.add(setting);
        log.info("User {} tightened {} {} -> {} (applies now)", userId, setting, current, value);
      } else {
        if (existing != null && existing.newValue().compareTo(value) == 0) {
          continue;
        }
        if (existing != null) {
          cancel(userId, existing, "replaced", now);
        }
        repository.insertPending(
            new PendingSettingChange(0, userId, setting, current, value, now, nextReset));
        repository.append(
            DisciplineEngine.event(
                userId,
                DisciplineEventType.SETTING_PENDING,
                setting.key(),
                "%s will loosen from %s to %s at the next reset"
                    .formatted(setting.label(), current.toPlainString(), value.toPlainString()),
                now));
        log.info(
            "User {} asked to loosen {} {} -> {}; waits until {}",
            userId,
            setting,
            current,
            value,
            nextReset);
      }
    }
    DisciplineProfile after = engine.profile(userId);
    engine.evaluate(userId);
    return new SettingsChangeResult(after.settings(), tightened, repository.findPending(userId));
  }

  /** Withdraws a waiting change and logs it. */
  private void cancel(UUID userId, PendingSettingChange p, String why, Instant now) {
    repository.resolvePending(p.id(), false, now);
    repository.append(
        DisciplineEngine.event(
            userId,
            DisciplineEventType.SETTING_CANCELLED,
            p.setting().key(),
            "Waiting change of %s to %s %s"
                .formatted(p.setting().label(), p.newValue().toPlainString(), why),
            now));
  }
}
