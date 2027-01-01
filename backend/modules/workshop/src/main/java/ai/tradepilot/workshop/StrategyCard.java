package ai.tradepilot.workshop;

import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.common.strategy.StrategyNickname;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Map;
import java.util.TreeMap;

/**
 * One strategy of a broker account, in words for the trader and as values for the account that runs
 * it. The rest of the workshop never looks inside {@code spec}, so an account can describe its
 * strategies as it likes.
 *
 * @param id stable fingerprint: the same rules always get the same id
 * @param market key of the market
 * @param type how long its trades are held
 * @param name its own name, for example "Copper Falcon"
 * @param kind kind of entry in a few words
 * @param candle candle size code, for example {@code 15m}
 * @param entry when it trades, in plain words
 * @param exit what it holds and when it closes, in plain words
 * @param spec every value of its rules
 */
public record StrategyCard(
    String id,
    String market,
    TradingStyle type,
    String name,
    String kind,
    String candle,
    String entry,
    String exit,
    Map<String, String> spec) {

  /** Sorts the values, so stored cards compare as equal. */
  public StrategyCard {
    spec = new TreeMap<>(spec);
  }

  /**
   * A card whose id and name follow from its rules.
   *
   * @param market key of the market
   * @param type how long its trades are held
   * @param kind kind of entry in a few words
   * @param candle candle size code
   * @param entry when it trades
   * @param exit what it holds and when it closes
   * @param spec every value of its rules
   * @return the card
   */
  public static StrategyCard of(
      String market,
      TradingStyle type,
      String kind,
      String candle,
      String entry,
      String exit,
      Map<String, String> spec) {
    String id = fingerprint(market + "|" + type + "|" + candle + "|" + new TreeMap<>(spec));
    return new StrategyCard(
        id, market, type, StrategyNickname.of(type, id), kind, candle, entry, exit, spec);
  }

  /** The same strategy under another name, for one that had a name before it had a card. */
  public StrategyCard named(String other) {
    return new StrategyCard(id, market, type, other, kind, candle, entry, exit, spec);
  }

  /** The first 16 hex digits of SHA-256. */
  private static String fingerprint(String text) {
    try {
      byte[] hash =
          MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8));
      return HexFormat.of().formatHex(hash).substring(0, 16);
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException("SHA-256 is part of every JDK", e);
    }
  }
}
