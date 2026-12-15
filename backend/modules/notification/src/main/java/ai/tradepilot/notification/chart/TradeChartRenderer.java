package ai.tradepilot.notification.chart;

import ai.tradepilot.common.domain.Candle;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Stroke;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import org.springframework.stereotype.Component;

/**
 * Draws a trade as a PNG picture for Telegram (ADR-0065), in the app's dark chart style: candles, a
 * red zone from the entry to the stop, a green zone from the entry to the furthest target, labelled
 * lines for entry, stop, targets 1-3 and the exit, and markers where the trade went in and out.
 * Plain Java2D (part of the JDK), so no new library and no browser is needed.
 *
 * <p>Pure: the same {@link TradeChart} always gives the same picture, so it is tested without
 * Spring or a network.
 */
@Component
public class TradeChartRenderer {

  private static final Color BACKGROUND = new Color(0x0f172a);
  private static final Color GRID = new Color(0x1e293b);
  private static final Color TEXT = new Color(0xe2e8f0);
  private static final Color MUTED = new Color(0x94a3b8);
  private static final Color UP = new Color(0x22c55e);
  private static final Color DOWN = new Color(0xef4444);
  private static final Color ENTRY = new Color(0x60a5fa);
  private static final Color EXIT = new Color(0xf59e0b);

  private static final int LEFT = 16;
  private static final int AXIS = 136;
  private static final int TOP = 74;
  private static final int BOTTOM = 52;

  /**
   * Draws the picture.
   *
   * @param chart what to show
   * @param width width in pixels
   * @param height height in pixels
   * @return the PNG bytes
   * @throws IllegalArgumentException when there are no candles
   * @throws UncheckedIOException when the PNG could not be written
   */
  public byte[] render(TradeChart chart, int width, int height) {
    if (chart.candles().isEmpty()) {
      throw new IllegalArgumentException("a chart needs candles");
    }
    BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
    Graphics2D g = image.createGraphics();
    try {
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      g.setRenderingHint(
          RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
      g.setColor(BACKGROUND);
      g.fillRect(0, 0, width, height);
      Plot plot = Plot.of(chart, width, height);
      grid(g, chart, plot);
      zones(g, chart, plot);
      candles(g, chart.candles(), plot);
      levels(g, chart, plot);
      markers(g, chart, plot);
      texts(g, chart, width, height);
    } finally {
      g.dispose();
    }
    return png(image);
  }

  /** Light horizontal grid lines, with prices on the right axis where no level label will sit. */
  private static void grid(Graphics2D g, TradeChart c, Plot p) {
    g.setFont(font(Font.PLAIN, 13));
    List<Integer> taken = new ArrayList<>();
    for (BigDecimal level : Plot.levels(c)) {
      taken.add(p.y(level.doubleValue()));
    }
    int lines = 6;
    for (int i = 0; i <= lines; i++) {
      double price = p.low + (p.high - p.low) * i / lines;
      int y = p.y(price);
      g.setColor(GRID);
      g.drawLine(p.left, y, p.right, y);
      if (taken.stream().noneMatch(t -> Math.abs(t - y) < 18)) {
        g.setColor(MUTED);
        g.drawString(format(price, p.decimals), p.right + 8, y + 4);
      }
    }
  }

  /** The risk zone (entry to stop) and the reward zone (entry to the furthest target). */
  private static void zones(Graphics2D g, TradeChart c, Plot p) {
    int from = c.openedAt() == null ? p.left : Math.max(p.left, p.x(c.openedAt()));
    int to =
        c.closedAt() == null
            ? p.right
            : Math.min(p.right, p.x(c.closedAt()) + (int) Math.round(p.candle));
    if (to <= from) {
      to = p.right;
    }
    g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0.16f));
    fillBetween(g, DOWN, p, c.entry().doubleValue(), c.stop().doubleValue(), from, to);
    if (!c.targets().isEmpty()) {
      double furthest = c.targets().getLast().doubleValue();
      fillBetween(g, UP, p, c.entry().doubleValue(), furthest, from, to);
    }
    g.setComposite(AlphaComposite.SrcOver);
  }

  /** Fills the band between two prices. */
  private static void fillBetween(
      Graphics2D g, Color color, Plot p, double a, double b, int from, int to) {
    int y1 = p.y(Math.max(a, b));
    int y2 = p.y(Math.min(a, b));
    g.setColor(color);
    g.fillRect(from, y1, to - from, Math.max(1, y2 - y1));
  }

  /** Candle bodies and wicks. */
  private static void candles(Graphics2D g, List<Candle> candles, Plot p) {
    int body = Math.max(1, (int) Math.round(p.candle * 0.7));
    for (int i = 0; i < candles.size(); i++) {
      Candle k = candles.get(i);
      int center = p.left + (int) Math.round(p.candle * (i + 0.5));
      boolean up = k.close().compareTo(k.open()) >= 0;
      g.setColor(up ? UP : DOWN);
      g.drawLine(center, p.y(k.high().doubleValue()), center, p.y(k.low().doubleValue()));
      int top = p.y(Math.max(k.open().doubleValue(), k.close().doubleValue()));
      int bottom = p.y(Math.min(k.open().doubleValue(), k.close().doubleValue()));
      g.fillRect(center - body / 2, top, body, Math.max(1, bottom - top));
    }
  }

  /** Labelled lines: entry, stop, targets and the exit. */
  private static void levels(Graphics2D g, TradeChart c, Plot p) {
    Stroke solid = new BasicStroke(2f);
    Stroke dashed =
        new BasicStroke(
            1.6f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, new float[] {8f, 6f}, 0f);
    List<Label> labels = new ArrayList<>();
    line(g, p, c.entry().doubleValue(), ENTRY, solid, "Entry", labels);
    line(g, p, c.stop().doubleValue(), DOWN, dashed, "Stop", labels);
    for (int i = 0; i < c.targets().size(); i++) {
      line(g, p, c.targets().get(i).doubleValue(), UP, dashed, "TP" + (i + 1), labels);
    }
    if (c.exit() != null) {
      line(g, p, c.exit().doubleValue(), EXIT, solid, "Exit", labels);
    }
    drawLabels(g, p, labels);
  }

  /** One horizontal level line; its label is drawn later so labels can be spread apart. */
  private static void line(
      Graphics2D g,
      Plot p,
      double price,
      Color color,
      Stroke stroke,
      String name,
      List<Label> out) {
    int y = p.y(price);
    g.setColor(color);
    g.setStroke(stroke);
    g.drawLine(p.left, y, p.right, y);
    g.setStroke(new BasicStroke(1f));
    out.add(new Label(name + " " + format(price, p.decimals), y, color));
  }

  /** Draws the level labels on the axis, nudged apart so none overlap. */
  private static void drawLabels(Graphics2D g, Plot p, List<Label> labels) {
    g.setFont(font(Font.BOLD, 13));
    FontMetrics fm = g.getFontMetrics();
    int h = fm.getHeight() + 2;
    List<Label> sorted = new ArrayList<>(labels);
    sorted.sort((a, b) -> Integer.compare(a.y, b.y));
    int last = Integer.MIN_VALUE;
    for (Label l : sorted) {
      int y = Math.max(l.y, last + h);
      last = y;
      int w = fm.stringWidth(l.text) + 10;
      int x = p.right + 2;
      g.setColor(l.color);
      g.fillRoundRect(x, y - h / 2, w, h, 6, 6);
      g.setColor(BACKGROUND);
      g.drawString(l.text, x + 5, y + fm.getAscent() / 2 - 1);
    }
  }

  /** A triangle where the trade went in and a circle where it came out. */
  private static void markers(Graphics2D g, TradeChart c, Plot p) {
    if (c.openedAt() != null) {
      int x = p.x(c.openedAt()) + (int) Math.round(p.candle / 2);
      int y = p.y(c.entry().doubleValue());
      int s = 9;
      g.setColor(ENTRY);
      if (c.longTrade()) {
        g.fillPolygon(new int[] {x - s, x + s, x}, new int[] {y + 2 * s, y + 2 * s, y + 4}, 3);
      } else {
        g.fillPolygon(new int[] {x - s, x + s, x}, new int[] {y - 2 * s, y - 2 * s, y - 4}, 3);
      }
    }
    if (c.closedAt() != null && c.exit() != null) {
      int x = p.x(c.closedAt()) + (int) Math.round(p.candle / 2);
      int y = p.y(c.exit().doubleValue());
      g.setColor(EXIT);
      g.fillOval(x - 7, y - 7, 14, 14);
      g.setColor(BACKGROUND);
      g.drawOval(x - 7, y - 7, 14, 14);
    }
  }

  /** Title, subtitle and the reason at the bottom. */
  private static void texts(Graphics2D g, TradeChart c, int width, int height) {
    g.setColor(TEXT);
    g.setFont(font(Font.BOLD, 24));
    g.drawString(c.title(), LEFT, 34);
    g.setColor(MUTED);
    g.setFont(font(Font.PLAIN, 15));
    g.drawString(c.subtitle(), LEFT, 58);
    if (!c.footer().isEmpty()) {
      g.setColor(TEXT);
      g.setFont(font(Font.PLAIN, 15));
      g.drawString(fit(g.getFontMetrics(), c.footer(), width - 2 * LEFT), LEFT, height - 18);
    }
  }

  /** Cuts a text to a width with an ellipsis. */
  static String fit(FontMetrics fm, String text, int width) {
    if (fm.stringWidth(text) <= width) {
      return text;
    }
    String cut = text;
    while (!cut.isEmpty() && fm.stringWidth(cut + "…") > width) {
      cut = cut.substring(0, cut.length() - 1);
    }
    return cut.stripTrailing() + "…";
  }

  /** The JDK's logical sans-serif font, present on every platform. */
  private static Font font(int style, int size) {
    return new Font(Font.SANS_SERIF, style, size);
  }

  /** A price with a fixed number of decimals. */
  private static String format(double price, int decimals) {
    return BigDecimal.valueOf(price)
        .setScale(decimals, java.math.RoundingMode.HALF_UP)
        .toPlainString();
  }

  /** Encodes the picture as PNG. */
  private static byte[] png(BufferedImage image) {
    try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
      ImageIO.write(image, "png", out);
      return out.toByteArray();
    } catch (IOException e) {
      throw new UncheckedIOException("Could not write the chart picture", e);
    }
  }

  /** A level label waiting to be placed. */
  private record Label(String text, int y, Color color) {}

  /**
   * The drawing area and the price-to-pixel and time-to-pixel scales.
   *
   * @param left left edge of the candles
   * @param right right edge of the candles (the axis starts here)
   * @param top top edge
   * @param bottom bottom edge
   * @param low lowest price shown
   * @param high highest price shown
   * @param first open time of the first candle
   * @param step candle size in milliseconds
   * @param candle candle width in pixels
   * @param decimals decimals for prices
   */
  private record Plot(
      int left,
      int right,
      int top,
      int bottom,
      double low,
      double high,
      Instant first,
      long step,
      double candle,
      int decimals) {

    /** Fits every candle and every level, with a little room above and below. */
    static Plot of(TradeChart c, int width, int height) {
      double low = Double.MAX_VALUE;
      double high = -Double.MAX_VALUE;
      for (Candle k : c.candles()) {
        low = Math.min(low, k.low().doubleValue());
        high = Math.max(high, k.high().doubleValue());
      }
      for (BigDecimal level : levels(c)) {
        low = Math.min(low, level.doubleValue());
        high = Math.max(high, level.doubleValue());
      }
      double pad = Math.max((high - low) * 0.06, Math.abs(high) * 0.0005);
      int left = LEFT;
      int right = width - AXIS;
      Instant first = c.candles().getFirst().openTime();
      long step = c.candles().getFirst().timeframe().duration().toMillis();
      double candle = (right - left) / (double) (c.candles().size() + 2);
      return new Plot(
          left,
          right,
          TOP,
          height - BOTTOM,
          low - pad,
          high + pad,
          first,
          step,
          candle,
          decimals(c.entry()));
    }

    /** Every level line of a chart: targets, entry, stop and the exit when known. */
    static List<BigDecimal> levels(TradeChart c) {
      List<BigDecimal> levels = new ArrayList<>(c.targets());
      levels.add(c.entry());
      levels.add(c.stop());
      if (c.exit() != null) {
        levels.add(c.exit());
      }
      return levels;
    }

    /** The pixel row of a price. */
    int y(double price) {
      return (int) Math.round(top + (high - price) / (high - low) * (bottom - top));
    }

    /** The pixel column of the candle that holds a moment. */
    int x(Instant at) {
      long index = Math.floorDiv(at.toEpochMilli() - first.toEpochMilli(), step);
      return left + (int) Math.round(candle * index);
    }

    /** Two decimals for small prices like gold, none for big ones like Bitcoin. */
    private static int decimals(BigDecimal entry) {
      return entry.abs().compareTo(BigDecimal.valueOf(10_000)) >= 0 ? 0 : 2;
    }
  }
}
