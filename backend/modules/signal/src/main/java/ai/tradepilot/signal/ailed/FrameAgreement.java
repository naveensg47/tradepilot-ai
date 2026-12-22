package ai.tradepilot.signal.ailed;

import ai.tradepilot.analysis.priceaction.MarketStructure;
import ai.tradepilot.analysis.priceaction.PriceActionReader;
import ai.tradepilot.analysis.priceaction.Structure;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Direction;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.marketdata.CandleRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Reads a scalp top-down on the 5 minute, 15 minute and hourly charts together (ADR-0116).
 *
 * <p>A 5 minute candle alone does not predict much: a scalp only has room when the 15 minute and
 * hourly charts are not both leaning the other way. This class gives the AI one line with the three
 * charts' direction, and refuses a scalp that both bigger charts work against. Missing candles
 * never block a trade: an unknown chart counts as sideways.
 */
@Component
public class FrameAgreement {

  private static final Logger log = LoggerFactory.getLogger(FrameAgreement.class);

  /** The charts a scalp is read on, smallest first. */
  public static final List<Timeframe> SCALP_FRAMES =
      List.of(Timeframe.M5, Timeframe.M15, Timeframe.H1);

  /** Candles read per chart for its structure. */
  static final int CANDLES = 200;

  private final CandleRepository candles;
  private final PriceActionReader reader;

  /**
   * Creates the check.
   *
   * @param candles stored closed candles
   * @param reader reads the market structure of a chart
   */
  public FrameAgreement(CandleRepository candles, PriceActionReader reader) {
    this.candles = candles;
    this.reader = reader;
  }

  /**
   * One chart's direction at a moment.
   *
   * @param timeframe the chart
   * @param structure its structure, {@link MarketStructure#unknown()} when too few candles
   */
  public record Frame(Timeframe timeframe, MarketStructure structure) {

    /** Whether this chart leans against a trade in that direction. */
    boolean against(Direction direction) {
      Structure trend = structure.trend();
      return direction == Direction.LONG ? trend == Structure.DOWN : trend == Structure.UP;
    }

    /** The chart in a few words, for example "15m falling". */
    String plain() {
      return timeframe.code()
          + " "
          + switch (structure.trend()) {
            case UP -> "rising";
            case DOWN -> "falling";
            case SIDEWAYS -> "sideways";
          };
    }
  }

  /**
   * The 5 minute, 15 minute and hourly charts' structure at a moment.
   *
   * @param symbol instrument
   * @param at the moment of the read; only candles closed by then count
   * @return one frame per chart, smallest first
   */
  public List<Frame> frames(String symbol, Instant at) {
    List<Frame> frames = new ArrayList<>(SCALP_FRAMES.size());
    for (Timeframe tf : SCALP_FRAMES) {
      MarketStructure structure = MarketStructure.unknown();
      try {
        List<Candle> closed = candles.findLatest(symbol, tf, tf.floor(at), CANDLES);
        structure = reader.structureOf(closed);
      } catch (RuntimeException e) {
        log.warn(
            "{} {} structure unavailable for the scalp check: {}",
            symbol,
            tf.code(),
            e.getMessage());
      }
      frames.add(new Frame(tf, structure));
    }
    return frames;
  }

  /**
   * The three charts as one line for the AI's brief.
   *
   * @param symbol instrument
   * @param at the moment of the read
   * @return for example "Scalp charts together: 5m rising, 15m sideways, 1h falling.\n"
   */
  public String describe(String symbol, Instant at) {
    List<Frame> frames = frames(symbol, at);
    StringBuilder text = new StringBuilder("Scalp charts together (read 1h, then 15m, then 5m): ");
    for (int i = 0; i < frames.size(); i++) {
      text.append(i == 0 ? "" : ", ").append(frames.get(i).plain());
    }
    return text.append(".\n").toString();
  }

  /**
   * Why a scalp in this direction has no room, when both bigger charts lean against it.
   *
   * @param symbol instrument
   * @param at the moment of the entry
   * @param direction the scalp's side
   * @return the reason in plain words, or empty when the scalp may go ahead
   */
  public Optional<String> scalpAgainst(String symbol, Instant at, Direction direction) {
    List<Frame> frames = frames(symbol, at);
    List<Frame> bigger = frames.subList(1, frames.size());
    if (bigger.stream().allMatch(f -> f.against(direction))) {
      String why =
          "A %s scalp works against both the %s and %s charts; a 5 minute candle alone does not"
                  .formatted(
                      direction == Direction.LONG ? "buy" : "sell",
                      bigger.get(0).plain(),
                      bigger.get(1).plain())
              + " predict enough.";
      log.info("{} scalp {} refused: {}", symbol, direction, why);
      return Optional.of(why);
    }
    return Optional.empty();
  }
}
