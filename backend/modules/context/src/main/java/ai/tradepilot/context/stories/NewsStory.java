package ai.tradepilot.context.stories;

import ai.tradepilot.common.domain.NewsHeadline;
import java.time.Instant;

/**
 * One story that many publishers write about.
 *
 * @param topic the word its headlines share, for example "iran"
 * @param headline the headline that says most of it
 * @param publishers how many publishers wrote about it
 * @param firstAt when the first of these headlines came out
 */
public record NewsStory(String topic, NewsHeadline headline, int publishers, Instant firstAt) {}
