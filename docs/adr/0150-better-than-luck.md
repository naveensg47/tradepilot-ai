# ADR-0150: A strategy must beat luck, counted over every try

**Status:** Accepted (2026-12-27; changes the "held up" verdict of ADR-0030 and ADR-0067, follows ADR-0147)

## Context
Strategies that passed every check stopped making money as soon as they were picked (ADR-0147). The
search chooses finalists on the older months and judges them on the unseen ones. But it then calls
the finalists that did well on the unseen months "passed", so among many finalists the lucky ones
pass. One search of one market replays 2,800 to 3,800 combinations.

The obvious cure is a final stretch of months that no choice ever touches. It was tested first, by
running the search again as of the start of each past month: 24 searches on Bitcoin (Delta), 25 on
gold futures, 4 on Delta gold and 62 on three other coins as a cross-check. All results are after costs.

| Bitcoin and gold futures together | Passed | Next six months, per trade |
| --- | --- | --- |
| Checks as they were | 115 picks | -0.06R (90% range -0.14 to +0.03) |
| Also made money in 2 to 6 final months | 29 to 48 picks | -0.02R to -0.06R |
| Also clearly made money in the final months (80% sure) | 8 to 14 picks | -0.04R to -0.11R |
| Same, allowing for the number of finalists | none | |

A few final months hold too few trades to tell skill from luck, and they take months away from a gold
history of only eight.

## Decision
- **Every combination the search tries, not only the finalists, goes into a comparison with luck**
  (`LuckTest`). It splits the whole history into 15-day blocks and makes 1,000 worlds without skill by
  turning the results of whole blocks around at random, the same blocks for every combination. In each
  world it notes the strongest combination. Statisticians call this a max-statistic sign-flip test.
- **New check `BEATS_LUCK`:** "passed every check" needs a result that at most 5% of those worlds reach
  (`tradepilot.research.max-luck-pct`). Without it a strategy is "promising, not proven" at best. The
  other checks stay.
- The whole history counts, because the comparison already allows for the choosing. Nothing is held back.
- **When nothing passes, the Strategies page says "Nothing found here beats luck."** A search from before
  this change asks to be repeated.
- **Strategies in use are not touched.** They can still be adopted while only promising. Where the 07:00
  check would have switched to a strategy that now fails only this check, the old one stays; it is
  not stopped for want of a replacement.
- Results are stamped `research-v3`. The new check is stored inside the existing result: no migration.

## What it does on past prices
- **None of the 115 past searches would have passed anything**, where the old checks passed 201 picks.
- So it cannot be shown that what it passes keeps making money: there was nothing to follow.
- It does recognise a strong edge. Measured by planting an edge in one intraday or swing
  combination at a time (60 or more trades, on Delta gold 40 or more):

| True result per trade | Bitcoin, 2 years | Gold futures, 2 years | Delta gold, 8 months |
| --- | --- | --- | --- |
| +0.2R | 16% found | 0% | 0% |
| +0.3R | 38% | 6% | 4% |
| +0.5R | 74% | 59% | 31% |
| +0.8R | 97% | 93% | 65% |

  "Not proven" therefore does not mean "bad", least of all for gold on Delta. Blocks of 15 days were
  chosen over 30 because they found planted edges more often, not because of what passed.

## Alternatives considered
- **A final untouched stretch.** Tested above: weak passes were no better, strict ones never came.
- **Correct only the finalists on the unseen months.** Valid too, but it found a planted +0.5R edge in
  23% of cases on Bitcoin where counting every try over the whole history found 73% to 75%.
- **Divide the 5% by the number of tries.** Too strict: many tries are near copies of each other.
- **Three years instead of two for Bitcoin.** Nothing passed either.
- **Refuse to adopt what does not pass.** Would leave every place empty on the testnet, against the
  trader's wish for trades. The page says what it knows and the trader decides.

## Consequences
- "Passed every check" becomes rare, and the page will often say that nothing beats luck.
- The after-picking record of ADR-0147 is about the older checks and shows only beside their passes.
- A search takes a few seconds longer.
- Only one search is counted at a time: searching again and again until something passes would bring luck back.
- Limits: gold used futures prices for the two-year replay, neighbouring months overlap, and scalps were
  not replayed month by month.
