package ai.tradepilot.backtest.research.engine;

import java.util.Locale;

/** Accounting on resolved ADR-0092 fills. Changing costs could also change the trade path. */
record ReplayAttribution(
    double gross,
    double fees,
    double spread,
    double slip,
    double stopExtra,
    double funding,
    double net) {
  static ReplayAttribution of(SimulatedTrade t, double risk, CostModel c) {
    if (!(risk > 0 && Double.isFinite(risk)) || t.reason() == SimulatedTrade.Exit.END_OF_DATA)
      throw new IllegalArgumentException(
          "Expected resolved trade and finite positive stop distance");
    boolean maker = t.reason() == SimulatedTrade.Exit.TARGET;
    boolean stop =
        t.reason() == SimulatedTrade.Exit.STOP || t.reason() == SimulatedTrade.Exit.BREAK_EVEN;
    int marketFills = maker ? 1 : 2;
    double fees = (c.fee(t.entryPrice(), false) + c.fee(t.exitPrice(), maker)) / risk;
    double funding =
        c.funding().paid(t.direction(), t.entryTime(), t.exitTime(), t.entryPrice()) / risk;
    double spread = marketFills * c.spreadPoints() / 2 / risk;
    double slip = marketFills * c.slippagePoints() / risk;
    double residual = t.costR() - fees - spread - slip - funding;
    double implied = t.direction() * (t.exitPrice() - t.entryPrice()) / risk - fees - funding;
    if (!Double.isFinite(implied - t.r())
        || Math.abs(implied - t.r()) > 1e-8
        || !Double.isFinite(residual)
        || residual < -1e-8
        || ((!stop || c.stopSlipAtr() == 0) && residual > 1e-8))
      throw new IllegalArgumentException("Fill accounting mismatch");
    return new ReplayAttribution(
        t.r() + t.costR(), fees, spread, slip, stop ? Math.max(0, residual) : 0, funding, t.r());
  }

  static void report(String key, PairedReplay.Arm arm, double risk, CostModel costs) {
    int n = arm.resolved().size();
    if (n == 0) return;
    double gross = 0, fees = 0, spread = 0, slip = 0, extra = 0, funding = 0, net = 0;
    int positive = 0, erased = 0;
    for (var observation : arm.resolved()) {
      var a = of(observation.trade(), risk, costs);
      gross += a.gross;
      fees += a.fees;
      spread += a.spread;
      slip += a.slip;
      extra += a.stopExtra;
      funding += a.funding;
      net += a.net;
      if (a.gross > 1e-8) {
        positive++;
        if (a.net <= 0) erased++;
      }
    }
    if (n != arm.stats().trades()
        || Math.abs(net - arm.stats().totalR()) > 1e-7
        || Math.abs(gross - fees - spread - slip - extra - funding - net) > 1e-7)
      throw new IllegalStateException("Arm totals do not reconcile");
    System.out.printf(
        Locale.ROOT,
        "COST,%s,%d,%d,%d,%.8f,%.8f,%.8f,%.8f,%.8f,%.8f,%.8f%n",
        key,
        n,
        positive,
        erased,
        gross / n,
        fees / n,
        spread / n,
        slip / n,
        extra / n,
        funding / n,
        net / n);
  }
}
