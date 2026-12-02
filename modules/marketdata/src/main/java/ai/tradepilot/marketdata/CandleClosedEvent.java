package ai.tradepilot.marketdata;

import ai.tradepilot.common.domain.Candle;
import java.time.Instant;

/**
 * Published once per instrument and timeframe when a new candle has closed and been stored. It is
 * the trigger for the analysis pipeline (TDD section 5) and becomes the {@code candle-closed} Kafka
 * topic if modules are split into services.
 *
 * @param candle the closed candle
 * @param detectedAt when the platform noticed the close
 */
public record CandleClosedEvent(Candle candle, Instant detectedAt) {}
