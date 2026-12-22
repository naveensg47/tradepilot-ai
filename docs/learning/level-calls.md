# Learning note: judging levels (ADR-0122)

## Concepts
- **Support and resistance**: prices where the market turned before. Stops and orders gather there.
- **Fake breakout**: price goes through a level, fills breakout buyers and stops, then comes back.
- **Base rate**: how often something happens anyway. "It broke on volume" means little until you know
  how often breaks on volume fail. Here, about three in four still came back to the level.
- **Look-ahead bias**: a test that uses data you would not have had yet. Our first study read the
  hourly candle before it had closed, and showed an edge that did not exist. If a result looks too
  good, look for this first.
- **Scoring a forecast**: compare with a fair guess. The target and the "wrong" distance are equal, so
  a coin flip scores about 50%.

## Patterns
- **Pure core, thin shell**: `LevelReader` and `LevelCallScorer` take candles and return values;
  `LevelOutlookBrief` and `LevelCallService` load data around them.
- **Derived, not stored**: results are worked out from candles when asked for.

## Explore
1. Read `LevelReaderTest.neverReadsCandlesThatCameLater`: it guards against look-ahead bias.
2. Call `GET /api/v1/insights/level-calls?symbol=XAUTUSD` and compare a finished call with the chart.
3. Search the log for "level habits counted" to see the numbers for each market.
