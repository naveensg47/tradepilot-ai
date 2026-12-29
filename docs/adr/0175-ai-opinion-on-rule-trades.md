# ADR-0175: The AI gives its opinion on trades a fixed rule took

**Status:** Accepted (2026-12-29; asked for by Naveen the same day: "Just add the AI's review for such
trades and let the trade happen based on fixed rule as it is"). Builds on ADR-0135 and ADR-0143.

## Context
Four sources trade on a fixed rule without asking the AI on the testnet: adopted strategies (ADR-0143),
multi-day trades (ADR-0145), the sideways trial (ADR-0146) and the news trade (ADR-0168). Their trades
showed the rule's own words and "the AI was not asked". After the close every trade gets an AI review
(ADR-0135), but while such a trade runs the trader could not read what the AI thinks of it.

## Decision
1. **One opinion per trade, asked after the entry.** `TradeOpinionService` looks every 15 seconds for a
   running trade that a rule took without the AI. The AI gets the trade, its rule, the charts, levels,
   buyers against sellers, live inputs and news, and answers: likes it, not sure, or would not take it;
   the strongest point for and against; and what to watch.
2. **It cannot touch the trade.** The job runs on its own, reads trades that are already open and writes
   only to `trade_opinion` (V83). Nothing that trades reads that table. The AI is told that the rule
   decides and not to advise closing or moving anything.
3. **Only while it is fresh.** A trade gets its opinion within an hour of the entry. When the AI cannot
   answer, it is asked again every 5 minutes in that hour. A trade that closed first gets none.
4. **Shown** on the trade's page, with running and finished trades, and in AI Insights. The list of running
   trades shows only the verdict.
5. **Inside the daily AI cap.** About the size of a closing review, so an estimated $0.03 to $0.05 each.
6. **The real account does not change.** There the AI must still agree before a strategy trades (ADR-0143),
   and its reason is already shown. The other three sources trade only on the testnet.

## Alternatives considered
- **Ask before the entry and ignore the answer.** Delays every entry by some seconds, which matters most
  for the news trade.
- **Ask in the code that places the trade.** Four places to change, and an AI failure would sit next to an
  order.
- **Listen for the trade-opened event.** Quicker by seconds, but trades opened while the AI was not
  reachable would be missed. A table can be asked again.
- **Let a "would not take it" cut the size or close the trade.** The test of ADR-0142 found no sign that the
  AI's veto picks the better trades.

## Consequences
- The opinion is given up to a minute after the entry, so the price can already have moved a little.
- The verdicts are stored with each trade, so "do trades the AI likes do better?" can be answered later
  from real trades. Until then the opinion is something to read, not a signal.
- `TRADEPILOT_TRADE_OPINION=false` switches it off.
