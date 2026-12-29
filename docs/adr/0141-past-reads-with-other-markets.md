# ADR-0141: Test the AI with funding, the dollar, yields and crude

**Status:** Accepted (2026-12-26; extends ADR-0137)

## Context
On 245 past moments the AI was right about as often as a guess, with both versions of its
instructions. Those reads had charts only. Before changing more wording, we want to know whether more
*information* helps. News and the order book of the past are gone (ADR-0140 keeps them from now on),
but other inputs of the live read can be rebuilt.

## Decision
A third version in "Test the AI": the live instructions, word for word, also shown funding, open
interest, the dollar index, euro/dollar, the US 10-year yield and crude oil.

- **Same words as live.** `PastInputs` fills the same fields of `SetupRequest`, and the market lines
  come from the same `MacroQuote`.
- **No peeking.** Only hours that had ended are used, so a price can be up to an hour older than live
  would have it. The dollar index reaches the live app 30 minutes late, so it is late here too.
- **A market that was closed is left out**, as in live reads, and the AI is told so.
- **Its own tag.** Scores of reads with and without these inputs never mix.
- **Old moments first.** A version is asked about moments other versions already answered before new
  ones are drawn. Comparing it with the current instructions on 200 moments then costs 200 answers,
  not 400. This applies only when none of the chosen versions was asked there, so the cost shown
  before the start stays right.
- **All or nothing.** When one of these histories cannot be loaded, the test does not start, because
  reads with and without it must not mix.

Sources: funding and open interest from Delta's public history (stored with the research candles as
`FUNDING:` and `OI:`), the rest from Yahoo's hourly history, read again for each test.

## Alternatives considered
- **Give both versions the extra inputs.** Twice the cost, and wording made no visible difference.
- **Fifteen-minute prices.** Yahoo keeps those for 60 days only; the test covers six months.

## Consequences
- If this version is not better either, more of the same inputs is not the way, and the next question
  is news and the order book, once enough live reads are stored.
- The four-hour forecast is judged on moments spread over months. A small gain of a few points stays
  invisible, as ADR-0137 explains.
