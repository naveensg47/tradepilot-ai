# ADR-0140: Keep everything the AI was shown with each live read

**Status:** Accepted (2026-12-26; builds on ADR-0137)

## Context
"Test the AI" (ADR-0137) found on 245 past moments that the AI, given charts alone, is right about as
often as a guess, and that other wording makes no visible difference. The live AI sees more than
charts: news, the order book, the dollar, yields, crude and funding. Whether those help is the next
question, and it could not be answered: news and the order book of a past moment cannot be fetched
again, and the text the live AI was given was thrown away after the call.

## Decision
Every live read that is stored as a decision also keeps its full `SetupRequest` as JSON in
`ai_read_facts` (V76). This covers the autopilot's own reads, the plans found by code rules, and the
signals of adopted strategies.

- **The whole request, not selected parts.** A later test can then ask the same question again,
  word for word, with other instructions or with one part left out.
- **Its own table.** It is large and only tests read it, so the lists and pages that read
  `analysis_run` stay fast. It is deleted together with its decision.
- **Never in the way of a trade.** If saving fails, the app logs a warning and carries on.

"Analyse now" stores no decision, so it keeps no facts either.

## Alternatives considered
- **More columns on `analysis_run`.** Every new input would need a migration, and the pages would
  drag the text along.
- **Store the finished prompt text.** Simple, but a test could not leave a part out or change the
  wording around it.
- **Buy past order book and news data.** Costs money, and it would not match what the app itself saw.

## Consequences
- Useful tests on news and the order book become possible after some weeks of live reads.
- The database grows with each read. Nothing is deleted automatically yet.
- Changing the parts of `SetupRequest` must keep old rows readable: add fields, do not rename them.
