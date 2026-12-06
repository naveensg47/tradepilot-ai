package ai.tradepilot.marketdata.live;

import ai.tradepilot.common.exchange.StreamState;
import java.time.Instant;

/**
 * Health of the live price feed, shown in the UI as a connection badge.
 *
 * @param state current connection state
 * @param since when the feed entered this state
 * @param lastTickAt when the last price arrived, {@code null} if none yet
 */
public record PriceFeedStatus(StreamState state, Instant since, Instant lastTickAt) {}
