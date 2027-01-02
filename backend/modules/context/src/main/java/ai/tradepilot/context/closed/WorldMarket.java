package ai.tradepilot.context.closed;

/** Markets that trade longer than others and so show what news did while those were shut. */
public enum WorldMarket {
  /** S&P 500 futures, shut only at weekends and for an hour a day. */
  US_SHARES("ES=F"),
  /** Brent crude futures. */
  OIL("BZ=F"),
  /** A token backed by gold (PAXG), traded around the clock. */
  GOLD_TOKEN("PAXG-USD"),
  /** Bitcoin, traded around the clock. */
  BITCOIN("BTC-USD");

  private final String symbol;

  WorldMarket(String symbol) {
    this.symbol = symbol;
  }

  /** Its symbol at the price feed. */
  public String symbol() {
    return symbol;
  }
}
