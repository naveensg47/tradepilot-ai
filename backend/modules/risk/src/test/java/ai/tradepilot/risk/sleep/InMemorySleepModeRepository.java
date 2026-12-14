package ai.tradepilot.risk.sleep;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/** Test double for {@link SleepModeRepository}, with the same never-shorten rule as the SQL. */
public class InMemorySleepModeRepository implements SleepModeRepository {

  private final Map<UUID, SleepSettings> rows = new HashMap<>();

  /** {@inheritDoc} */
  @Override
  public Optional<SleepSettings> find(UUID userId) {
    return Optional.ofNullable(rows.get(userId));
  }

  /** {@inheritDoc} */
  @Override
  public void save(UUID userId, SleepSettings s, Instant at) {
    SleepSettings old = rows.get(userId);
    Instant committed = later(old == null ? null : old.committedUntil(), s.committedUntil());
    rows.put(
        userId,
        new SleepSettings(s.scheduleEnabled(), s.start(), s.end(), s.awayUntil(), committed));
  }

  /** {@inheritDoc} */
  @Override
  public void commit(UUID userId, Instant until, Instant at) {
    SleepSettings s = rows.get(userId);
    if (s != null) {
      rows.put(
          userId,
          new SleepSettings(
              s.scheduleEnabled(),
              s.start(),
              s.end(),
              s.awayUntil(),
              later(s.committedUntil(), until)));
    }
  }

  /** The later of two times, ignoring nulls like SQL GREATEST. */
  private static Instant later(Instant a, Instant b) {
    if (a == null) {
      return b;
    }
    return b == null || a.isAfter(b) ? a : b;
  }
}
