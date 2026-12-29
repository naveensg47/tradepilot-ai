package ai.tradepilot.risk.discipline;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** In-memory {@link DisciplineRepository} for unit tests (Fake pattern). */
final class InMemoryDisciplineRepository implements DisciplineRepository {

  final Map<UUID, DisciplineProfile> profiles = new HashMap<>();
  final List<PendingSettingChange> pending = new ArrayList<>();
  final List<DisciplineEvent> events = new ArrayList<>();
  private long nextId = 1;

  @Override
  public int ensureProfiles(DisciplineSettings defaults, Instant now) {
    return 0;
  }

  @Override
  public DisciplineProfile loadOrCreate(UUID userId, DisciplineSettings defaults, Instant now) {
    return profiles.computeIfAbsent(
        userId, id -> new DisciplineProfile(id, defaults, null, null, DisciplineState.ACTIVE, now));
  }

  @Override
  public List<DisciplineProfile> findAll() {
    return List.copyOf(profiles.values());
  }

  @Override
  public void updateSetting(UUID userId, DisciplineSetting setting, BigDecimal value, Instant now) {
    DisciplineProfile p = profiles.get(userId);
    profiles.put(
        userId,
        new DisciplineProfile(
            userId,
            p.settings().with(setting, value),
            p.killedAt(),
            p.resumeAt(),
            p.lastState(),
            now));
  }

  @Override
  public void markKilled(UUID userId, Instant now) {
    DisciplineProfile p = profiles.get(userId);
    profiles.put(
        userId, new DisciplineProfile(userId, p.settings(), now, null, p.lastState(), now));
  }

  @Override
  public void setResumeAt(UUID userId, Instant resumeAt, Instant now) {
    DisciplineProfile p = profiles.get(userId);
    profiles.put(
        userId,
        new DisciplineProfile(userId, p.settings(), p.killedAt(), resumeAt, p.lastState(), now));
  }

  @Override
  public void clearKill(UUID userId, Instant now) {
    DisciplineProfile p = profiles.get(userId);
    profiles.put(
        userId, new DisciplineProfile(userId, p.settings(), null, null, p.lastState(), now));
  }

  @Override
  public boolean compareAndSetState(
      UUID userId, DisciplineState expected, DisciplineState next, Instant now) {
    DisciplineProfile p = profiles.get(userId);
    if (p.lastState() != expected) {
      return false;
    }
    profiles.put(
        userId, new DisciplineProfile(userId, p.settings(), p.killedAt(), p.resumeAt(), next, now));
    return true;
  }

  @Override
  public List<PendingSettingChange> findPending(UUID userId) {
    return pending.stream().filter(p -> p.userId().equals(userId)).toList();
  }

  @Override
  public void insertPending(PendingSettingChange c) {
    pending.add(
        new PendingSettingChange(
            nextId++,
            c.userId(),
            c.setting(),
            c.oldValue(),
            c.newValue(),
            c.requestedAt(),
            c.appliesAt()));
  }

  @Override
  public void resolvePending(long id, boolean applied, Instant now) {
    pending.removeIf(p -> p.id() == id);
  }

  @Override
  public void append(DisciplineEvent event) {
    events.add(event);
  }

  @Override
  public synchronized boolean appendOnceSince(DisciplineEvent event, Instant since) {
    if (hasEventSince(event.userId(), event.type(), since)) {
      return false;
    }
    append(event);
    return true;
  }

  @Override
  public synchronized boolean appendSwitch(
      DisciplineEvent event, DisciplineEventType on, DisciplineEventType off) {
    DisciplineEventType newest = null;
    for (DisciplineEvent e : events) {
      if (event.userId().equals(e.userId()) && (e.type() == on || e.type() == off)) {
        newest = e.type();
      }
    }
    boolean isOn = newest == on;
    if (event.type() == on ? isOn : !isOn) {
      return false;
    }
    append(event);
    return true;
  }

  @Override
  public boolean enteredStateSince(
      UUID userId, DisciplineState state, Instant since, String exceptWhy) {
    return events.stream()
        .anyMatch(e ->
            userId.equals(e.userId())
                && e.type() == DisciplineEventType.STATE_CHANGED
                && state.name().equals(e.reason())
                && !(e.detail() != null && e.detail().endsWith(exceptWhy))
                && !e.occurredAt().isBefore(since));
  }

  @Override
  public boolean hasEventSince(UUID userId, DisciplineEventType type, Instant since) {
    return events.stream()
        .anyMatch(
            e -> userId.equals(e.userId()) && e.type() == type && !e.occurredAt().isBefore(since));
  }

  @Override
  public List<DisciplineEvent> recentEvents(UUID userId, int limit) {
    return events.stream()
        .sorted(Comparator.comparing(DisciplineEvent::occurredAt).reversed())
        .limit(limit)
        .toList();
  }

  @Override
  public Optional<DisciplineProfile> find(UUID userId) {
    return Optional.ofNullable(profiles.get(userId));
  }
}
