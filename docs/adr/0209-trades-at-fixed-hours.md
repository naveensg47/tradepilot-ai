# ADR-0209: Gold trades at the nightly pause, and two Bitcoin rules practise at the US open

**Status:** Accepted (2027-01-02). Adds to ADR-0146 and ADR-0168.

## Context
Naveen wants trades inside the day, built around the hours when the market is busiest. So the hours were mapped
first, and about 26,000 rules were then tested on them after costs: Bitcoin since 2020, gold since 2009 and the
Nifty and Sensex since 2017. Rules were chosen on the older years and judged once on 2025 and 2026.

**When it moves (2024 to 2026, summer times in India; about an hour later in winter).**

| Market | Busiest | Quietest |
| --- | --- | --- |
| Bitcoin | 18:30 to 21:30, up to 1.9 times a usual hour | 08:30 to 11:30 |
| Gold | 17:30 to 21:30, 1.5 to 1.8 times a usual hour | 02:30 to 03:30, the world market's pause |
| Nifty and Sensex | 09:15 to 10:15, twice a usual hour; then 14:15 to 15:15 | midday |

**How it moves.** A busy hour is large but its direction is close to a coin flip: a move goes on about half the
time. Breaks of the opening range, fades and session breakouts made about nothing before costs and lost after.

**What was left.** Results are after costs, as a part of the price.

| Rule | Old years | 2025 and 2026 |
| --- | --- | --- |
| Gold night return | gold token since 2020: 911 trades, 55% won, +0.022% | Delta, April to December 2026: 86 trades, 63% won, +0.058% |
| Bitcoin turn at the US open | 2020 to 2024: 196 trades, +0.40% | 78 trades, 49% won, +0.145%, could be luck |
| Bitcoin with the US morning | 2020 to 2024: 388 trades, +0.11% | 208 trades, +0.014%, about nothing |

The gold rule has a reason to work. The world's gold market closes for an hour at 17:00 New York time while
Delta's gold keeps trading with few people in it, and the price drifts. It tends to come back when the market
opens again. On Binance's gold future in 2026 it also gained (132 trades, 58% won, +0.032%).
The Delta prices were already seen when the rule was written, so its Delta numbers flatter it. Expect less.

## Decision
1. **Gold night return** places testnet orders. Monday to Thursday at 17:55 New York, when gold moved more than
   0.05% since 17:00, trade back. Stop 0.3%, target 0.6%, closed at 18:30.
2. **Bitcoin turn at the US open** and **Bitcoin with the US morning** practise only: their trades are worked
   out from real prices with costs, and no order is sent.
3. The gold orders risk at most 1%, go through every safety check, never run on a real account and switch
   themselves off after losing 3R. A switch on the Trades page does the same by hand.
4. Each rule is judged after 30 trades counted from 4 January 2027.

## Alternatives considered
- **Orders for the Bitcoin rules too.** Their recent results cannot be told from luck. Practice costs nothing.
- **Entering gold after the market reopens.** The gain is gone by then.
- **Trading the gap between Delta's gold and the world price by the minute.** 27 versions, all lost after costs.
- **Nifty and Sensex rules.** 13 of 318 beat costs in 2017 to 2020, none of them in 2024 to 2026.

## Consequences
- The three rules give about five chances a week together, two of them with orders.
- The gold gain per trade is small, about $2 an ounce, and was smaller from August 2026 (about +0.02%) than before
  (about +0.11%). It may fade.
- The app must run at 03:25 in summer and 04:25 in winter, Indian time.
- A gold trade that is already open blocks that night's trade.
- The private exit test (from 4 January) counts these as fixed-rule trades, not as the AI's.
- `V92` adds `hour_trade_switch`. `TRADEPILOT_HOUR_TRADES_ENABLED=false` switches everything off.
