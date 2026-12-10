package ai.tradepilot.common.domain;

import java.time.Instant;
import java.util.Objects;

/**
 * One news headline from a public feed (ADR-0028). Only the title and its source are kept: enough
 * for the AI to sense the mood and for the user to follow the link, without copying articles.
 *
 * @param title the headline
 * @param source publisher name, for example "CoinDesk"
 * @param url link to the article, may be {@code null}
 * @param publishedAt when it was published
 */
public record NewsHeadline(String title, String source, String url, Instant publishedAt) {

  /** Requires a title, a source and a time, and trims the title. */
  public NewsHeadline {
    Objects.requireNonNull(title, "title");
    Objects.requireNonNull(source, "source");
    Objects.requireNonNull(publishedAt, "publishedAt");
    title = title.strip();
  }
}
