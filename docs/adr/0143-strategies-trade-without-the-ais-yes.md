# ADR-0143: On the testnet, strategies trade without the AI's yes

**Status:** Accepted (2026-12-26; changes ADR-0136, section 3, after the test of ADR-0142)

## Context
A strategy in use traded only when the AI agreed with its signal (ADR-0136). The test of ADR-0142 ran
on 2026-12-26 with 200 past strategy trades since July:

| | Trades | Average after costs (1R = the amount risked) |
| --- | --- | --- |
| AI agreed | 24 | +0.45R |
| AI turned down | 176 | +0.38R |

The AI blocked 88% of the trades, and the difference between the two groups can be luck. A strategy
gives only a few signals a week, so a veto like that leaves almost no trades to learn from.

## Decision
- **On the testnet, a strategy's signal is traded without asking the AI.** That is also how it was
  tested, and it saves the seconds and the money of the call.
- **With the real account the AI must still agree.** Real money needs better evidence than this.
- **Everything else stays:** one trade per market, the bigger-charts check when it is switched on, the
  buyers and sellers check, the discipline gate, position size and the kill switch.
- **No extra size.** The trade counts as one at the style's lowest conviction.
- **The question is still stored** (`ai_read_facts`, ADR-0140), with the news and the order book of that
  moment. So the AI's veto can be tested again later on what it sees live.
- `TRADEPILOT_STRATEGIES_NEED_AI=true` in `.env` brings the veto back on the testnet.

## What the test does not show
- With only 24 agreed trades, a real benefit of the veto could still be hidden.
- The AI had no news and no order book in the test.
- The strategies were chosen partly on the same months, so +0.38R is too good to expect live.

## Alternatives considered
- **Keep the veto until there is more proof.** It would cost most of the trades meanwhile, on an
  account without real money.
- **Ask the AI but ignore its answer.** Gives the same comparison, but delays each entry and pays full
  price. Asking later with the stored question costs half.
- **Drop the veto for the real account too.** Too early.

## Consequences
- More testnet trades from strategies, and more of them will lose than the averages above suggest.
- An open strategy trade holds its market more often, so the AI's own ideas get fewer chances there.
