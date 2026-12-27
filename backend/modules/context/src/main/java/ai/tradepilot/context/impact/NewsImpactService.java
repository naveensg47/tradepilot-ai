package ai.tradepilot.context.impact;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * What past US releases did to bitcoin and gold (ADR-0167). The measurements ship with the app as
 * two small files made by {@code tools/news-impact}, so nothing is downloaded or computed while it
 * trades. They are read once at startup and never change after that.
 */
@Service
public class NewsImpactService {

  private static final Logger log = LoggerFactory.getLogger(NewsImpactService.class);
  private static final String RELEASES = "/news-impact/news-impact.csv";
  private static final String NORMAL = "/news-impact/news-impact-normal.csv";

  private final Map<NewsKind, KindImpact> impacts = new EnumMap<>(NewsKind.class);

  /** Reads both files. A broken file is a build mistake, so it stops the start. */
  public NewsImpactService() {
    Map<NewsKind, Map<String, List<PastRelease>>> byKind = new EnumMap<>(NewsKind.class);
    for (String[] c : rows(RELEASES)) {
      PastRelease release =
          new PastRelease(
              Instant.parse(c[1]), c[2], number(c[3]), number(c[4]), number(c[5]), number(c[6]));
      byKind
          .computeIfAbsent(NewsKind.valueOf(c[0]), k -> new TreeMap<>())
          .computeIfAbsent(release.symbol(), s -> new ArrayList<>())
          .add(release);
    }
    Map<NewsKind, List<MarketImpact>> markets = new EnumMap<>(NewsKind.class);
    for (String[] c : rows(NORMAL)) {
      NewsKind kind = NewsKind.valueOf(c[0]);
      markets
          .computeIfAbsent(kind, k -> new ArrayList<>())
          .add(MarketImpact.of(c[1], byKind.get(kind).get(c[1]), number(c[2]), number(c[3])));
    }
    markets.forEach((kind, list) ->
        impacts.put(
            kind,
            new KindImpact(
                kind,
                list.stream().map(MarketImpact::level).min(Comparator.naturalOrder()).get(),
                List.copyOf(list),
                byKind.get(kind).values().stream()
                    .flatMap(List::stream)
                    .sorted(Comparator.comparing(PastRelease::time).reversed())
                    .toList())));
    log.info("Past effect of news loaded for {} kinds of US releases", impacts.size());
  }

  /**
   * Every measured kind, the one that moved prices most first.
   *
   * @return the kinds
   */
  public List<KindImpact> all() {
    return impacts.values().stream()
        .sorted(Comparator.comparingDouble(NewsImpactService::timesNormal).reversed())
        .toList();
  }

  /**
   * What news with this title did in the past.
   *
   * @param title calendar title
   * @return the past effect, or empty when this news was never measured
   */
  public Optional<KindImpact> of(String title) {
    return NewsKind.of(title).map(impacts::get);
  }

  /**
   * One line for the AI: how far this kind of news usually moves one market.
   *
   * @param title calendar title
   * @param symbol the market
   * @return the line, or empty when this news or market was never measured
   */
  public Optional<String> line(String title, String symbol) {
    return of(title)
        .flatMap(k -> k.markets().stream().filter(m -> m.symbol().equals(symbol)).findFirst())
        .map(m ->
            String.format(
                Locale.ROOT,
                "- past effect of %s here (%d releases since 2024): the first hour usually"
                    + " reached %.2f%% from the price before (an ordinary hour: %.2f%%), one in"
                    + " five reached %.2f%% or more; %d of %d stood higher after an hour",
                NewsKind.of(title).orElseThrow().label(),
                m.count(),
                m.hour(),
                m.normalHour(),
                m.strongHour(),
                m.upAfterHour(),
                m.count()));
  }

  /** The first hour against an ordinary one, averaged over the markets. */
  private static double timesNormal(KindImpact k) {
    return k.markets().stream().mapToDouble(m -> m.hour() / m.normalHour()).average().orElse(0);
  }

  /** Reads a bundled file without its header line, split into cells. */
  private static List<String[]> rows(String file) {
    try (InputStream in = NewsImpactService.class.getResourceAsStream(file);
        BufferedReader reader =
            new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
      return reader.lines().skip(1).map(line -> line.split(",")).toList();
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot read " + file, e);
    }
  }

  /** Parses a percentage. */
  private static double number(String cell) {
    return Double.parseDouble(cell);
  }
}
