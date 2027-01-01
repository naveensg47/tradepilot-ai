package ai.tradepilot.indexes;

import ai.tradepilot.common.domain.HardDay;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.Set;
import java.util.TreeMap;
import java.util.zip.GZIPInputStream;
import org.springframework.stereotype.Component;

/**
 * Real one minute prices of Nifty 50 around its hardest days from 2018 to 2020 (ADR-0204), kept
 * with the app because the free feed forgets minutes after a month. Read once, on first use.
 *
 * <p>Source: Zenodo record 10899828, public domain (CC0). Made by {@code
 * backend/modules/indexes/tools/index-archive.py}.
 */
@Component
class HardDayArchive {

  /** The one index the archive has. */
  static final String MARKET = "NIFTY50";

  private static final String FOLDER = "/index-archive/";

  /** Everything in the archive. */
  private record Content(
      Map<LocalDate, String> stories,
      NavigableMap<LocalDate, Candle> days,
      NavigableMap<LocalDate, List<Candle>> minutes) {}

  private Content content;

  /**
   * The archive's days.
   *
   * @param market key of the index
   * @return the days with what happened, oldest first; empty for another index
   */
  List<HardDay> days(String market) {
    if (!MARKET.equals(market)) {
      return List.of();
    }
    NavigableMap<LocalDate, Candle> all = content().days();
    List<HardDay> out = new ArrayList<>();
    content()
        .stories()
        .forEach((day, story) -> {
          Candle c = all.get(day);
          out.add(
              HardDay.of(
                  day,
                  all.lowerEntry(day).getValue().close(),
                  c.high(),
                  c.low(),
                  c.close(),
                  story));
        });
    return out;
  }

  /** Whether a day can be replayed from here. */
  boolean has(String market, LocalDate day) {
    return MARKET.equals(market) && content().stories().containsKey(day);
  }

  /**
   * One minute candles.
   *
   * @param from first day
   * @param to day after the last one
   * @return the stored ones, oldest first
   */
  List<Candle> minutes(LocalDate from, LocalDate to) {
    return content().minutes().subMap(from, to).values().stream().flatMap(List::stream).toList();
  }

  /** Daily candles, oldest first. */
  List<Candle> daily() {
    return List.copyOf(content().days().values());
  }

  /** Weekdays without trading in the years of the archive. */
  Set<LocalDate> holidays() {
    NavigableMap<LocalDate, Candle> days = content().days();
    Set<LocalDate> out = new HashSet<>();
    days.firstKey()
        .datesUntil(days.lastKey())
        .filter(d -> d.getDayOfWeek().getValue() <= 5 && !days.containsKey(d))
        .forEach(out::add);
    return out;
  }

  private synchronized Content content() {
    if (content == null) {
      Map<LocalDate, String> stories = new LinkedHashMap<>();
      for (String line : lines("stories.csv", false)) {
        int comma = line.indexOf(',');
        stories.put(LocalDate.parse(line.substring(0, comma)), line.substring(comma + 1));
      }
      NavigableMap<LocalDate, Candle> days = new TreeMap<>();
      for (String line : lines("nifty50-days.csv", false)) {
        String[] f = line.split(",");
        LocalDate day = LocalDate.parse(f[0]);
        days.put(day, candle(day.atStartOfDay(TradingDays.INDIA).toInstant(), f));
      }
      NavigableMap<LocalDate, List<Candle>> minutes = new TreeMap<>();
      for (String line : lines("nifty50-minutes.csv.gz", true)) {
        String[] f = line.split(",");
        LocalDateTime at = LocalDateTime.parse(f[0]);
        minutes
            .computeIfAbsent(at.toLocalDate(), d -> new ArrayList<>())
            .add(candle(at.atZone(TradingDays.INDIA).toInstant(), f));
      }
      content = new Content(stories, days, minutes);
    }
    return content;
  }

  private static Candle candle(Instant start, String[] f) {
    return new Candle(
        start,
        Double.parseDouble(f[1]),
        Double.parseDouble(f[2]),
        Double.parseDouble(f[3]),
        Double.parseDouble(f[4]));
  }

  private static List<String> lines(String name, boolean packed) {
    try (InputStream in = HardDayArchive.class.getResourceAsStream(FOLDER + name);
        BufferedReader reader =
            new BufferedReader(
                new InputStreamReader(
                    packed ? new GZIPInputStream(in) : in, StandardCharsets.UTF_8))) {
      return reader.lines().toList();
    } catch (IOException e) {
      throw new UncheckedIOException("The archive file " + name + " cannot be read", e);
    }
  }
}
