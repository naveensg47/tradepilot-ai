# ADR-0129: Every trade names its strategy

**Status:** Accepted (2026-12-24; builds on ADR-0031, ADR-0039, ADR-0060 and ADR-0114)

## Context
Naveen asked that every trade the autopilot takes or suggests says which strategy it is based on.
The app already stored the answer, but showed it nowhere a trader would look: the setup type
(`BREAK_RETEST`) was visible only in learning details, in code words, and never on the phone.

There is no single "strategy" either. A trade can come from the AI's own read of the market, from a
plan the AI made earlier that waited for its price, from a second try after a quick stop-out, or
from a strategy the trader adopted on the Strategies page. The label must say which, and must not
suggest that an AI read follows a tested strategy from that page.

## Decision
1. **One label with three parts** (`StrategyBasis` in `signal.basis`): a plain name ("Break and
   retest"), where the idea came from ("AI market read", "AI plan made in advance", "Second try after
   a quick stop-out", "Your adopted strategy"), and the AI's own reason.
2. **Worked out from stored facts, not asked from the AI again.** `StrategyBasisReader` reads the
   setup type, the adopted strategy, the ready trade that fired and the AI's words in one query per
   list. No migration, no prompt change, and past trades get their strategy too.
3. **The backend writes the words** (`StrategyName`), so the web app and Telegram call a trade the same
   thing. The switches cover every setup, so a new one does not compile without a name. An adopted
   strategy keeps the name it has on the Strategies page.
4. **Shown wherever a trade is**: Trades (running and finished, searchable), Home, the Autopilot
   signals, waiting trades, the chart's live trades and AI plan, Analyse now, AI Insights, the day
   replay, and the Telegram alerts for a trade waiting, fired, opened and closed. An idea the AI
   suggested but a rule stopped shows its strategy as well.

## Alternatives
- **Ask the AI for a strategy name.** Free text would drift ("retest long", "S/R flip") and could not be
  counted later; the fixed setup types can.
- **Store the label with the trade.** A second copy of what the row already says, and nothing for old
  trades.
- **Names in the web app only.** Telegram would need its own copy.

## Consequences
- The strategy is the AI's label for what it saw. It explains a trade; it is not proof that the pattern
  works, and nothing decides on it.
- "AI market read" covers both the AI's own idea and a chart setup found by code that the AI confirmed:
  the difference is not stored.
- Results per strategy can now be shown in the same words, as a later step.
