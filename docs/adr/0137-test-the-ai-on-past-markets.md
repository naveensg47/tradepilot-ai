# ADR-0137: Test the AI on past markets before trusting it

**Status:** Accepted (2026-12-26; extended by ADR-0141: other markets, and known moments are asked again by new versions)

## Context
The goal is an autopilot that really predicts the market. A study of the trades up to 24 December
found that the AI's entries reached their targets about as often as random entries. Every change to
its instructions since then has been a guess: live trading gives a few calls a day, so it takes
weeks to see whether a change helped, and the market has changed by then.

## Decision
A page, "Test the AI", asks the AI about random past moments and compares it with chance.

### 1. No peeking
- **The model must not remember the answer.** Only moments after its training data ends are used,
  set per model (`tradepilot.ai-test.clean-from`). A model without a date cannot be tested.
- **The app must not leak it.** `PastCandles` hands out only candles that had closed by the moment.
- **What was not recorded is said to be missing:** news and calendar, funding and open interest,
  order book, other markets, the AI's own earlier calls and waiting trades. Live reads have these
  and may do better, so a test says how well the AI reads the *chart*.

### 2. Two questions, each against its own chance
- **Direction.** The AI also gives the chance that the price is higher four hours later. That gives a
  result for every moment, also when it plans no trade. "Chance" is what someone with the same share
  of up and down calls would get by luck, not a flat 50%, so a rising market does not flatter an AI
  that always says up.
- **Trades.** The plan passes the live rules, then follows five-minute candles to the first target or
  the stop. The stop wins when one candle touches both. Fees, spread and slippage are taken off. It
  is compared with 40 random entries on the same side, with the same stop and target, within three
  days either side.

### 3. Honest about luck
A result is "better" or "worse" only at 2.6 standard errors, about 1 in 100 by luck. That is stricter
than the usual 1 in 20 because there are several versions, two questions and repeated looks. Under
50 forecasts or 30 reads with a trade it says "too few". Before starting, the page says how large an
edge the chosen size can show: 50 moments need a lead of about 24 points, 100 need 17, 200 need 12
and 400 need 9. Moments are spread evenly, at least four hours apart and never reused, so every test
adds to the same score.

### 4. Versions of the instructions
All chosen versions answer the same moments, so the comparison is pair by pair. There are two: the
live one, and "Forecast first", which is much shorter and has the AI weigh up against down before it
looks for a trade. The second exists only in tests. Using it live would be a separate change.

### 5. Money
- The page shows the expected cost and the most it can cost (twice that) before the start button.
- Questions go through Anthropic's Message Batches at half price. Answers take up to a day, usually
  under an hour.
- Test spending counts toward the daily AI limit ($10 then, $5 since 2026-12-26). Before each group the app keeps back what
  the live reads still need today. When too little is left, the test waits for another day, so
  most of it runs at weekends.
- The cost of a group is set aside **before** it is sent. If the app stops in between, the money
  counts as spent and the group is not sent again.

### 6. It cannot trade
The code sits in the research module, which has no way to place an order (`ResearchCannotTradeTest`).
It never changes the live instructions.

Tables (V74): `ai_test`, `ai_test_batch`, `ai_test_answer`. Switch: `TRADEPILOT_AI_TEST=false`.

## Alternatives considered
- **Hide dates and prices and use older data.** More moments, but the model can recognise a famous
  move by its shape, and nobody could tell when it did.
- **Ask one at a time at full price.** Answers in minutes, but twice the cost, and it would compete
  with live reads.
- **Tell the AI how often such charts went up before.** Tempting, but those numbers would come from
  the period being tested.
- **Judge by win rate or profit alone.** A near target gives a high win rate without any skill.
- **Change the live instructions when a version wins.** Rejected: one test can still be luck, and
  the live AI has inputs the test lacks.

## Consequences
- A change to the instructions can be checked in a day or a weekend instead of weeks.
- A small edge stays invisible in a small test. Being right 53% of the time needs thousands of
  moments, and only a few hundred to about a thousand separate ones exist per market so far.
- When the model is changed, its clean dates start later and its score starts again.
- The scoring was checked with a fake AI that answers at random on 400 real moments: 54% right against
  50% by luck, trades +0.02R over random, both correctly called "not proven".
