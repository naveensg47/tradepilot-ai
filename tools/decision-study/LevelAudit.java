import ai.tradepilot.analysis.levels.LevelBehaviour;
import ai.tradepilot.analysis.levels.LevelCall;
import ai.tradepilot.common.domain.Candle;
import ai.tradepilot.common.domain.Timeframe;
import ai.tradepilot.signal.levelcalls.LevelCallScorer;
import ai.tradepilot.signal.levelcalls.MadeLevelCall;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;

/** Local adapter to the production scorer. Input is generated numeric data and fixed enum names. */
class LevelAudit {
  public static void main(String[] args) throws Exception {
    var calls = new ArrayList<MadeLevelCall>();
    var bars = new ArrayList<Candle>();
    try (var reader = new BufferedReader(new InputStreamReader(System.in))) {
      String line;
      while ((line = reader.readLine()) != null) {
        String[] f = line.split(",");
        if (f[0].equals("B")) {
          bars.add(new Candle(args[0], Timeframe.M5, Instant.ofEpochSecond(Long.parseLong(f[1])),
              new BigDecimal(f[2]), new BigDecimal(f[3]), new BigDecimal(f[4]),
              new BigDecimal(f[5]), BigDecimal.ZERO));
        } else {
          var call = new LevelCall(Double.parseDouble(f[2]), LevelBehaviour.valueOf(f[3]),
              Double.parseDouble(f[4]), "");
          calls.add(new MadeLevelCall(calls.size(), args[0],
              Instant.ofEpochSecond(0, new BigDecimal(f[1]).movePointRight(9).longValueExact()), call));
        }
      }
    }
    for (var scored : LevelCallScorer.score(calls, bars)) {
      System.out.println(scored.made().decisionId() + "," + scored.result() + ","
          + (scored.settledAt() == null ? 0 : scored.settledAt().getEpochSecond()));
    }
  }
}
