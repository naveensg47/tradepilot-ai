package ai.tradepilot.context.impact;

import java.util.Locale;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * The US releases whose past effect on bitcoin and gold was measured (ADR-0167). One release often
 * carries several titles in a calendar ("CPI m/m", "Core CPI m/m"); they all map to the same kind.
 *
 * <p>The order matters: the first kind whose pattern fits wins, so "ADP Non-Farm Employment Change"
 * is ADP's report and not the official jobs report.
 */
public enum NewsKind {
  /** ADP's count of private jobs. Its weekly estimate is a different, unmeasured release. */
  ADP("US private jobs (ADP)", "\\badp\\b"),
  /** Minutes of the last Fed meeting, three weeks later. */
  MINUTES("Fed meeting minutes", "\\b(fomc|fed)\\b.*\\bminutes\\b"),
  /** The Fed's rate decision with its statement, forecasts and press conference. */
  FOMC(
      "US interest rates (Fed)",
      "\\bfederal funds rate\\b|\\bfomc (statement|economic projections|press conference|rate)\\b"
          + "|\\b(fed|fomc)\\b.*\\b(rate|interest) decision\\b|^(us )?fomc$"),
  /** Consumer prices. The Cleveland Fed's own versions come out later and are left out. */
  CPI("US inflation (CPI)", "\\bcpi\\b|\\bconsumer price index\\b"),
  /** The official monthly jobs report. */
  JOBS(
      "US jobs report",
      "\\bnon-?\\s?farm\\b|\\bnfp\\b|\\bunemployment rate\\b|\\baverage hourly earnings\\b"
          + "|\\bjobs report\\b"),
  /** Producer prices. */
  PPI("US producer prices (PPI)", "\\bppi\\b|\\bproducer price"),
  /** Spending and the inflation number the Fed watches, one release. */
  PCE("US spending and PCE inflation", "\\bpce\\b|\\bpersonal (income|spending)\\b"),
  /** Economic growth, all three estimates. */
  GDP("US economic growth (GDP)", "\\bgdp\\b"),
  /** Shop sales. */
  RETAIL("US retail sales", "\\bretail sales\\b"),
  /** Open jobs. */
  JOLTS("US job openings (JOLTS)", "\\bjolts\\b|\\bjob openings\\b"),
  /** Weekly count of new jobless claims. */
  CLAIMS(
      "US weekly jobless claims",
      "\\bunemployment claims\\b|\\b(initial )?jobless claims\\b|\\binitial claims\\b"),
  /** Factory survey. */
  ISM_MFG("US factory survey (ISM)", "\\bism manufacturing\\b"),
  /** Services survey. */
  ISM_SVC("US services survey (ISM)", "\\bism (services|non-manufacturing)\\b"),
  /** Conference Board survey. */
  CONF("US consumer confidence", "\\bconsumer confidence\\b"),
  /** The first of the two monthly University of Michigan readings; the revision is unmeasured. */
  UOM("US consumer sentiment", "\\bprelim(inary)?\\b.*\\b(uom|michigan)\\b");

  /**
   * Titles that only look like a measured release: another country's numbers, the Cleveland Fed's
   * own versions of CPI and ADP's weekly estimate.
   */
  private static final Pattern NOT_MEASURED =
      Pattern.compile(
          "^(uk|gb|gbp|eu|eur|jp|jpy|ca|cad|au|aud|nz|nzd|ch|chf|cn|cny|in|inr|de|fr)\\s"
              + "|\\b(euro ?zone|euro area|german|french|italian|spanish|british|swiss|canada"
              + "|canadian|japan|japanese|china|chinese|india|indian|australia|australian)\\b"
              + "|\\bcleveland\\b|\\b(median|trimmed).*\\bcpi\\b|\\badp weekly\\b");

  private final String label;
  private final Pattern title;

  /**
   * @param label plain name shown to the trader
   * @param title what a calendar title of this kind looks like, in lower case
   */
  NewsKind(String label, String title) {
    this.label = label;
    this.title = Pattern.compile(title);
  }

  /**
   * The plain name.
   *
   * @return for example "US inflation (CPI)"
   */
  public String label() {
    return label;
  }

  /**
   * The kind a calendar title belongs to.
   *
   * @param title title from a feed or typed by the user
   * @return the kind, or empty when that news was never measured
   */
  public static Optional<NewsKind> of(String title) {
    String text = title.strip().toLowerCase(Locale.ROOT);
    if (NOT_MEASURED.matcher(text).find()) {
      return Optional.empty();
    }
    for (NewsKind kind : values()) {
      if (kind.title.matcher(text).find()) {
        return Optional.of(kind);
      }
    }
    return Optional.empty();
  }
}
