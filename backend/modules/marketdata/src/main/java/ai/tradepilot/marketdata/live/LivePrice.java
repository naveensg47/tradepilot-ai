package ai.tradepilot.marketdata.live;

import ai.tradepilot.common.domain.Ticker;

/**
 * Latest known price of one instrument, as returned to readers.
 *
 * @param ticker the cached snapshot
 * @param stale {@code true} if the snapshot is older than the configured limit; callers must not
 *     trade on a stale price
 */
public record LivePrice(Ticker ticker, boolean stale) {}
