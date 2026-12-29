# Better than luck (ADR-0150)

## The idea
Ask 3,000 people to flip a coin ten times and a few get ten heads. They are not skilled. A strategy
search is the same: with thousands of combinations, the best past result says little until you know
how good the best result would be **without any skill**.

## Flow
```
StrategySearch, per market
  every combination  -> FastSimulator -> LuckTest.add(trades)     nothing is stored
  finalists          -> the older checks (ADR-0067)
  all tries counted  -> LuckTest.luckPct(finalist) -> check BEATS_LUCK -> verdict
```

## Concepts
- **Multiple testing.** One test at 5% is fooled once in twenty. A hundred tests are fooled nearly every
  time. `LuckTestTest` shows both, and that judging against the best of all tries fixes it.
- **Sign flips.** Without skill, a good fortnight is as likely as an equally bad one. Turning blocks of
  results around at random makes histories that look like the real one but have no edge.
- **Blocks.** Trades close together share a market, so they turn together. Single trades would look
  more independent than they are.
- **The same turns for everyone.** Near copies move together in every world, so a thousand copies count
  as about one try. Dividing by the number of tries would punish them a thousand times.
- **Power.** A strict test also misses real edges. How often it does was measured by planting an edge.
  The answer (see the ADR) is why the page says "could be luck", not "does not work".
- **Data snooping by repetition.** The test counts one search. Changing the settings until something
  passes is a bigger search that nobody counted.

## How to explore
- Strategies page > a strategy > *All the numbers*: the line "Better than luck".
- Raise `tradepilot.research.max-luck-pct` to 20 and search again.
- Read `LuckTest`, then `LuckTestTest`, then `StrategySearch.withLuck`.
- Further reading: White's "Reality Check for Data Snooping" (2000), Romano and Wolf's step-down tests.
