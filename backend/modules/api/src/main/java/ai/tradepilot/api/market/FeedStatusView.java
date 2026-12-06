package ai.tradepilot.api.market;

import ai.tradepilot.marketdata.live.PriceFeedStatus;
import java.time.Instant;
import java.util.List;

/**
 * JSON shape of the live feed's health, shown as a connection badge in the UI.
 *
 * @param state {@code CONNECTED}, {@code CONNECTING}, {@code RECONNECTING} or {@code STOPPED}
 * @param since when the feed entered this state
 * @param lastTickAt when the last price arrived, {@code null} if none yet
 * @param symbols instruments being streamed
 */
public record FeedStatusView(
    String state, Instant since, Instant lastTickAt, List<String> symbols) {

  /**
   * Converts the module's status record.
   *
   * @param status feed status
   * @param symbols followed symbols
   * @return the view
   */
  public static FeedStatusView from(PriceFeedStatus status, List<String> symbols) {
    return new FeedStatusView(
        status.state().name(), status.since(), status.lastTickAt(), List.copyOf(symbols));
  }
}
