package ai.tradepilot.marketdata.live;

/**
 * Published when the live price feed connects, drops or stops.
 *
 * @param status the new status
 */
public record PriceFeedStatusChangedEvent(PriceFeedStatus status) {}
