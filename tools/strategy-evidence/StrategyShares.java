import ai.tradepilot.common.domain.TradingStyle;
import ai.tradepilot.risk.results.ResultsSizeRule;
import ai.tradepilot.risk.results.ResultsSizeSettings;
import ai.tradepilot.risk.results.TradeResult;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.util.ArrayList;

/** Read one newest-first history per decision. No application startup or service calls. */
public class StrategyShares {
  public static void main(String[] args) throws Exception {
    var settings = ResultsSizeSettings.defaults();
    var input = new BufferedReader(new InputStreamReader(System.in));
    String line;
    while ((line = input.readLine()) != null) {
      var fields = line.split(",");
      TradingStyle style = style(fields[0]);
      var all = new ArrayList<TradeResult>();
      var own = new ArrayList<TradeResult>();
      for (int i = 1; i < fields.length; i++) {
        var prior = fields[i].split(":");
        var trade = new TradeResult(style(prior[0]), new BigDecimal(prior[1]));
        all.add(trade);
        if (prior[2].equals("1") && style != null && style == trade.style()) own.add(trade);
      }
      if (all.size() > 60) throw new IllegalArgumentException("history limit");
      var base = ResultsSizeRule.judge(style, all, settings);
      boolean enough = own.size() >= settings.minTrades();
      var candidate = enough ? ResultsSizeRule.judge(style, own, settings) : base;
      System.out.println(base.share() + "," + candidate.share() + "," + enough);
    }
  }

  private static TradingStyle style(String value) {
    return value.equals("-") ? null : TradingStyle.valueOf(value);
  }
}
