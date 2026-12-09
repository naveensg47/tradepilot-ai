package ai.tradepilot.api.autopilot;

/**
 * The account's trading mode and whether real orders are possible.
 *
 * @param mode PAPER or EXCHANGE
 * @param exchangeAvailable {@code true} when the account may switch to exchange orders now
 * @param blocker why it may not, in plain words; null when it may
 * @param testnet {@code true} when the exchange is a test exchange (no real money)
 * @param exchange the exchange's id, for example {@code delta-india}
 */
public record TradingModeView(
    String mode, boolean exchangeAvailable, String blocker, boolean testnet, String exchange) {}
