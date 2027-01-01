package ai.tradepilot.backtest.pastday;

import java.util.Locale;

/** Small texts shared by the replays (ADR-0200). */
final class Words {

  private Words() {}

  /**
   * A trade in a few words, for example "Scalp buy".
   *
   * @param type {@code SCALP}, {@code INTRADAY} or {@code SWING}
   * @param side {@code BUY} or {@code SELL}
   * @return the words
   */
  static String trade(String type, String side) {
    return type.charAt(0)
        + type.substring(1).toLowerCase(Locale.ROOT)
        + " "
        + side.toLowerCase(Locale.ROOT);
  }
}
