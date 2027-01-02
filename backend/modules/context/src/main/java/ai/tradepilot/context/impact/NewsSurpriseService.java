package ai.tradepilot.context.impact;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;

/**
 * Which way bitcoin and gold went when US jobs or inflation came in above or below the forecast
 * (ADR-0210). Like {@link NewsImpactService} it reads a small file that ships with the app, once at
 * startup.
 */
@Service
public class NewsSurpriseService {

  private static final String FILE = "/news-impact/news-surprise.csv";

  /**
   * The one number of each release that was compared with its forecast. Other titles of the same
   * release, such as the unemployment rate, move prices the other way or were not measured.
   */
  private static final Map<String, NewsKind> MEASURED =
      Map.of("non-farm employment change", NewsKind.JOBS, "core cpi m/m", NewsKind.CPI);

  private final Map<NewsKind, List<SurpriseEffect>> effects = new EnumMap<>(NewsKind.class);

  /** Reads the file. A broken file is a build mistake, so it stops the start. */
  public NewsSurpriseService() {
    try (InputStream in = NewsSurpriseService.class.getResourceAsStream(FILE);
        BufferedReader reader =
            new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
      reader
          .lines()
          .skip(1)
          .map(line -> line.split(","))
          .forEach(c ->
              effects
                  .computeIfAbsent(NewsKind.valueOf(c[0]), k -> new ArrayList<>())
                  .add(
                      new SurpriseEffect(
                          c[1],
                          SurpriseEffect.Side.valueOf(c[2]),
                          Integer.parseInt(c[3]),
                          Integer.parseInt(c[4]),
                          Double.parseDouble(c[5]),
                          Integer.parseInt(c[6]),
                          Double.parseDouble(c[7]))));
    } catch (IOException e) {
      throw new UncheckedIOException("Cannot read " + FILE, e);
    }
  }

  /**
   * What a result above and below the forecast did, for every market.
   *
   * @param title calendar title, for example "Core CPI m/m"
   * @return the effects, or an empty list when this number was not measured
   */
  public List<SurpriseEffect> of(String title) {
    NewsKind kind = MEASURED.get(title.strip().toLowerCase(Locale.ROOT));
    return kind == null ? List.of() : List.copyOf(effects.get(kind));
  }

  /**
   * One line for the AI: where a market went on either side of the forecast.
   *
   * @param title calendar title
   * @param symbol the market
   * @return the line without its beginning, or an empty string when not measured
   */
  public String line(String title, String symbol) {
    return of(title).stream()
        .filter(e -> e.symbol().equals(symbol))
        .map(e ->
            String.format(
                Locale.ROOT,
                "%s forecast: higher after 15 min in %d of %d (middle move %+.2f%%), after an hour"
                    + " in %d (%+.2f%%)",
                e.side() == SurpriseEffect.Side.ABOVE ? "above" : "below",
                e.up15(),
                e.releases(),
                e.middle15(),
                e.up60(),
                e.middle60()))
        .collect(Collectors.joining("; "));
  }
}
