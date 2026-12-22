package ai.tradepilot.risk.quiet;

import java.time.Instant;
import java.util.Optional;

/** Test double: keeps the switches in memory. */
public class InMemoryQuietMarketRepository implements QuietMarketRepository {

  private QuietMarketSettings stored;

  /** {@inheritDoc} */
  @Override
  public Optional<QuietMarketSettings> find() {
    return Optional.ofNullable(stored);
  }

  /** {@inheritDoc} */
  @Override
  public void save(QuietMarketSettings settings, Instant at) {
    stored = settings;
  }
}
