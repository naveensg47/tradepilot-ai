package ai.tradepilot.signal.radar;

import java.time.Instant;
import java.util.List;

/**
 * The radar's view of one instrument at one moment.
 *
 * @param symbol instrument
 * @param at the moment it was worked out; no candle closing after it was read
 * @param frames one entry per candle size, smallest first
 * @param setups the setups seen, each once
 * @param mixed whether the sizes disagree (a long and a short setup at once)
 * @param complete whether every size had all its context; {@code false} means read {@link
 *     RadarFrame#missing()}
 */
public record RadarReading(
    String symbol,
    Instant at,
    List<RadarFrame> frames,
    List<RadarSetup> setups,
    boolean mixed,
    boolean complete,
    HourRange range) {

  /** Copies the lists. */
  public RadarReading {
    frames = List.copyOf(frames);
    setups = List.copyOf(setups);
  }
}
