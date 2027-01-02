package ai.tradepilot.context.stories;

import ai.tradepilot.common.domain.NewsHeadline;
import ai.tradepilot.context.news.NewsService;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * Finds the big stories among the headlines (ADR-0212). A story is big when many publishers write
 * about the same thing, so the word most of them share names it. Counting is enough here: no AI
 * call, and the same headlines always give the same answer.
 */
@Service
public class NewsStories {

  /** A shorter word is hardly ever a name. */
  private static final int SHORTEST = 4;

  private final NewsService news;
  private final NewsStorySettings settings;
  private final Clock clock;

  /**
   * @param news the headlines of every feed
   * @param settings words and limits
   * @param clock time source for the age limit
   */
  public NewsStories(NewsService news, NewsStorySettings settings, Clock clock) {
    this.news = news;
    this.settings = settings;
    this.clock = clock;
  }

  /** A headline with its publisher and the words that could name its story. */
  private record Read(NewsHeadline headline, String publisher, Set<String> words) {}

  /**
   * The big stories since a moment.
   *
   * @param from headlines from before are left out
   * @param most stories returned at most
   * @return the story with the most publishers first
   */
  public List<NewsStory> since(Instant from, int most) {
    Instant oldest = clock.instant().minus(settings.maxAge());
    List<Read> left =
        new ArrayList<>(
            news.since(from.isBefore(oldest) ? oldest : from).stream()
                .map(NewsStories::split)
                .filter(r -> r.words().stream().anyMatch(settings.shockWords()::contains))
                .toList());
    List<NewsStory> found = new ArrayList<>();
    while (found.size() < most) {
      Map<String, Set<String>> publishers = new HashMap<>();
      for (Read r : left) {
        r.words().stream()
            .filter(this::canName)
            .forEach(w -> publishers.computeIfAbsent(w, k -> new HashSet<>()).add(r.publisher()));
      }
      // The alphabet decides between equals, so the answer never depends on the map's order.
      String topic =
          publishers.keySet().stream()
              .min(
                  Comparator.comparingInt((String w) -> -publishers.get(w).size())
                      .thenComparing(Comparator.naturalOrder()))
              .orElse(null);
      if (topic == null || publishers.get(topic).size() < settings.minPublishers()) {
        break;
      }
      List<Read> about = left.stream().filter(r -> r.words().contains(topic)).toList();
      found.add(story(topic, about, publishers));
      left.removeAll(about);
    }
    return found;
  }

  /**
   * The stories every AI read gets, as headlines.
   *
   * @return the biggest stories within the age limit
   */
  public List<NewsHeadline> forAi() {
    return since(Instant.EPOCH, settings.forAi()).stream()
        .map(s ->
            new NewsHeadline(
                s.headline().title(),
                "big story, " + s.publishers() + " publishers",
                s.headline().url(),
                s.headline().publishedAt()))
        .toList();
  }

  /** Puts a story together; its headline is the one with the words other publishers use most. */
  private NewsStory story(String topic, List<Read> about, Map<String, Set<String>> publishers) {
    Read best =
        about.stream()
            .max(
                Comparator.comparingInt((Read r) ->
                        r.words().stream()
                            .filter(this::canName)
                            .mapToInt(w -> publishers.get(w).size())
                            .filter(n -> n > 1)
                            .sum())
                    .thenComparing(r -> r.headline().publishedAt()))
            .orElseThrow();
    Instant first =
        about.stream().map(r -> r.headline().publishedAt()).min(Instant::compareTo).orElseThrow();
    return new NewsStory(
        topic,
        new NewsHeadline(
            title(best.headline().title()),
            best.publisher(),
            best.headline().url(),
            best.headline().publishedAt()),
        publishers.get(topic).size(),
        first);
  }

  /** Whether a word can name a story. */
  private boolean canName(String word) {
    return word.length() >= SHORTEST
        && !settings.shockWords().contains(word)
        && !settings.commonWords().contains(word);
  }

  /** Google News puts the publisher behind the title: "Oil jumps - Reuters". */
  private static Read split(NewsHeadline h) {
    String title = title(h.title());
    String publisher =
        title.length() == h.title().length()
            ? h.source()
            : h.title().substring(title.length() + 3).strip();
    Set<String> words =
        Arrays.stream(title.toLowerCase(Locale.ROOT).split("[^\\p{L}]+"))
            .filter(w -> !w.isBlank())
            .collect(Collectors.toCollection(LinkedHashSet::new));
    return new Read(h, publisher, words);
  }

  /** The title without the publisher behind it. */
  private static String title(String full) {
    int dash = full.lastIndexOf(" - ");
    return dash > 0 ? full.substring(0, dash) : full;
  }
}
