package ai.tradepilot.indexes;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;

/** A clock that is moved by hand, so a past day can be played as if it were now (ADR-0200). */
final class ReplayClock extends Clock {

  private Instant now;

  /**
   * @param now the first moment
   */
  ReplayClock(Instant now) {
    this.now = now;
  }

  /** Moves to a moment. */
  void to(Instant moment) {
    now = moment;
  }

  /** {@inheritDoc} */
  @Override
  public Instant instant() {
    return now;
  }

  /** {@inheritDoc} */
  @Override
  public ZoneId getZone() {
    return TradingDays.INDIA;
  }

  /** Not needed: every user reads {@link #instant}. */
  @Override
  public Clock withZone(ZoneId zone) {
    throw new UnsupportedOperationException("A replay clock has one zone");
  }
}
