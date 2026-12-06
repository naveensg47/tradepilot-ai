package ai.tradepilot.marketdata.live;

import ai.tradepilot.common.domain.Ticker;

/**
 * Published for every live price update after it has been cached. Consumers (signal tracker, UI
 * stream) must handle it quickly; it fires about once per second per instrument.
 *
 * @param ticker the new price snapshot
 */
public record TickerUpdatedEvent(Ticker ticker) {}
