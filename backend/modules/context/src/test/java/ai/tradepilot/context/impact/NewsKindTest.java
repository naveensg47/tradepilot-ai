package ai.tradepilot.context.impact;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** Unit tests of {@link NewsKind}: calendar titles as Forex Factory and people write them. */
class NewsKindTest {

  @ParameterizedTest
  @CsvSource({
    "US Core CPI m/m, CPI",
    "US inflation (CPI), CPI",
    "US Non-Farm Employment Change, JOBS",
    "Nonfarm Payrolls, JOBS",
    "US Average Hourly Earnings m/m, JOBS",
    "US Unemployment Rate, JOBS",
    "US ADP Non-Farm Employment Change, ADP",
    "US Federal Funds Rate, FOMC",
    "US FOMC Press Conference, FOMC",
    "US FOMC, FOMC",
    "Fed Interest Rate Decision, FOMC",
    "US FOMC Meeting Minutes, MINUTES",
    "US Core PPI m/m, PPI",
    "US Core Retail Sales m/m, RETAIL",
    "US Advance GDP q/q, GDP",
    "US Core PCE Price Index m/m, PCE",
    "US Personal Spending m/m, PCE",
    "US JOLTS Job Openings, JOLTS",
    "US Unemployment Claims, CLAIMS",
    "US ISM Manufacturing PMI, ISM_MFG",
    "US ISM Services PMI, ISM_SVC",
    "US CB Consumer Confidence, CONF",
    "US Prelim UoM Consumer Sentiment, UOM"
  })
  void knowsTheUsualTitles(String title, NewsKind kind) {
    assertThat(NewsKind.of(title)).contains(kind);
  }

  @ParameterizedTest
  @ValueSource(
      strings = {
        "US Fed Chair Speaks",
        "US FOMC Member Waller Speaks",
        "US ADP Weekly Employment Change",
        "US Cleveland Fed Median CPI",
        "US Revised UoM Consumer Sentiment",
        "US Flash Manufacturing PMI",
        "UK CPI y/y",
        "German Prelim CPI m/m",
        "China GDP q/y"
      })
  void leavesOutWhatWasNeverMeasured(String title) {
    assertThat(NewsKind.of(title)).isEmpty();
  }
}
