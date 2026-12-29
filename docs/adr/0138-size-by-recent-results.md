# ADR-0138: Size by recent results

**Status:** Accepted (2026-12-26; built under Naveen's go-ahead to improve the product)

## Context
From 21 to 24 December gold won 10 of 15 trades and Bitcoin 3 of 9, at the same risk per trade. Two
ideas followed: trade smaller where results are poor, and give most of the day's trades to the market
that is trending when the other is sideways ("today's focus"). Both were checked on past data first.

### What the check found
All results are after fees, in R (multiples of the money risked). "Gap" is how much better the trades at
full size did than the ones the rule would have halved, with a 90% range from redrawing whole days or
weeks.

| Data | Rule below: full size | Halved | Gap (90% range) |
| --- | --- | --- | --- |
| 330 AI plans replayed on 5 minute candles, 11-24 Dec | -0.11 | -0.29 | +0.18 (-0.11 to +0.38) |
| 18 simple rule variants on 2 candle sizes, BTC 2 years | -0.25 | -0.29 | +0.04 (+0.01 to +0.07) |
| The same, gold 8 months | -0.18 | -0.28 | +0.10 (+0.05 to +0.14) |
| 64 real testnet trades, 11-24 Dec | -0.08 | -0.20 | +0.12 (-0.67 to +0.46) |

- **Recent results say a little about the next ones.** The gap points the same way in all four, but it is
  small, and on the AI's own plans and trades it may be luck. On the 64 real trades the loss would have
  been $15.90 instead of $26.18; trading everything a bit smaller, with the same total risk, gives
  $18.80. So most of the saving is from risking less, and a little from risking it in the right place.
- **Good runs say nothing.** Plans after an average of +0.2R or more did no better (-0.23R) than all
  plans (-0.21R). So winners are not sized up.
- **The focus market does not help.** AI plans in the market that was trending while the other was not:
  -0.39R (76 plans); in the quiet one: -0.03R (54). Over eight months of simple rules there was no
  difference (-0.28R and -0.31R, gap -0.03 to +0.09). It was **not built**, and Home does not name a
  focus market, because the label would suggest an edge that is not there.

The thresholds were chosen after looking at a few variants; five nearby settings gave plan gaps of
+0.02 to +0.28. This makes losing spells cheaper. It does not make a losing market profitable.

## Decision
1. **Group:** market and trade type (scalp, intraday, swing). A type with fewer than 8 closed trades is
   judged by all of its market's trades; a market with fewer than 8 is not judged.
2. **Rule** (`risk/results/ResultsSizeRule`): the size is halved when the average of the last 10 falls
   below -0.1R, and comes back when it reaches +0.1R. The gap between the two keeps one trade from
   switching the size.
3. **Nothing is stored about the state.** The rule replays the last 60 closed trades of the market.
   Results are per unit of risk, so trades at half size count fully towards the way back.
4. **It works with the other sizing rules:**
   - Setup quality (ADR-0064) and this rule multiply, since nearly every trade is graded "weaker".
   - With safety modes (ADR-0127) the two together never go below a quarter of the usual size.
   - The order is cut with `PositionSizer.sizeWithCut`, so a trade of at least one contract keeps one.
   - The shared Bitcoin and gold cap (ADR-0062) and every limit still apply after it.
5. **"No size increase after a loss" compares sizes before this cut.** Without that, a small Bitcoin loss
   would hold the next gold trade to Bitcoin's half size, the opposite of the aim. The share is kept on
   each check (`pre_trade_check.results_share`, V75).
6. **Shown** on Home ("Bitcoin trades at half size", with the results behind it) and in the trade's
   history ("3 contracts instead of the usual 6, because ...").

It never blocks a trade and never goes above a limit. Multi-day breakouts (ADR-0130) are left out: they
were tested at one size. Practice and exchange trades, and testnet and real money, are judged apart.
Switch: `TRADEPILOT_SIZE_BY_RESULTS=false`.

## Alternatives considered
- **Size winners up.** No evidence, and it would press the user's limits.
- **A longer window (20 or 30).** Similar on plans, worse on the real trades, and slower to let a market
  recover.
- **Stop trading the weak market.** Rejected: a stopped market can never show it has recovered, and
  rules should not block trades.
- **Judge each trade type only by its own trades.** Bitcoin has had 3 intraday trades with a known type,
  so nothing would change for weeks.

## Consequences
- With results up to 24 December, all Bitcoin trades start at half size; gold intraday keeps its size.
- Trades made by an adopted strategy count with the AI's trades of the same market and type.
- A paper trade's result is before fees, so practice is judged slightly kindly.
- Results on testnet do not carry over to a real account: it starts at the usual size.
- Backtests do not model this rule.
- Review after about 40 more trades: compare the average R of halved and full-size trades.
