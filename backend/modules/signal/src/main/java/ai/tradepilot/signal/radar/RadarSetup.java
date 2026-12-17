package ai.tradepilot.signal.radar;

import ai.tradepilot.analysis.priceaction.PriceActionSetupKind;
import ai.tradepilot.common.domain.Direction;
import java.util.List;

/**
 * One setup the radar sees, listed once however many candle sizes show it.
 *
 * @param direction long or short
 * @param kind which price action setup
 * @param timeframes the candle sizes that show it, smallest first
 * @param stop the stop from the largest size that shows it
 * @param target the target from the largest size that shows it, 0 when the path is clear
 * @param reason the plain sentence from the largest size that shows it
 */
public record RadarSetup(
    Direction direction,
    PriceActionSetupKind kind,
    List<String> timeframes,
    double stop,
    double target,
    String reason) {

  /** Copies the list. */
  public RadarSetup {
    timeframes = List.copyOf(timeframes);
  }
}
