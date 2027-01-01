# ADR-0197: Swing, intraday and scalp for Nifty and Sensex

**Status:** Accepted (2027-01-01; asked for by Naveen). Decisions 2 and 3 replaced by ADR-0198 the same day.

## Context
Naveen wants the three trade types of the Delta account for Nifty 50 and Sensex too, with swing meaning
options held up to a week, until they expire. Before that he chose to leave same-day options out, because
every rule tested lost money. ADR-0195 already suggests week-long futures trades.

### What past prices say
Rules were written down before looking. Option returns are a share of the price paid, which is the most
that can be lost, after Zerodha's charges and 0.5% of the price per side for the gap between buying and
selling. Real prices: 1 minute Nifty monthly options, 2017 to 2020. In its last five days a monthly option is
the same thing as a weekly one. Scripts and results: project files, `reviews/index-study/swing.py` and
`real_options.py`.

| Trade | Prices | Trades | Won | Average after costs (90% range) |
| --- | --- | --- | --- | --- |
| **Swing**, futures rule of ADR-0195 | index, 19 years | 522 / 537 | 39% | +7% / +8% of the amount risked |
| Swing, option on the same signals, to expiry | real, last 5 days | 73 | 32% | −5% (−41 to +32) |
| Swing, option on the 50-day trend's side, to expiry | real, last 5 days | 270 | 40% | +11% (−10 to +34) |
| Swing, option on the same signals, to expiry | estimated, Nifty / Sensex | 600 / 577 | 34% / 35% | 0% / +3% (about −10 to +13) |
| Swing, option on the 50-day trend's side | estimated since 2024, Nifty / Sensex | | | −4% / +7% |
| **Intraday**, best of nine option rules | real | 612 | 41% | −1.1%, a loss in each year |
| **Scalp**, five entries held 5, 15 or 30 minutes | real | 2,757 to 14,149 | 21% to 37% | −1.2% to −2.4% |
| Scalp with a gap of only 0.1% per side | real | the same | 29% to 42% | −0.4% to −1.6% |

The estimates use 85% of the India VIX, because that is what the real last-week prices implied (80% to 85%
in each year). At the full VIX the same option trades lose 13% to 15%, so the answer hangs on a price we
only know for 2017 to 2020. Trades into the same expiry count as one bet in the real swing ranges.

## Decision
1. **The Zerodha home has three tabs**: Swing (`/zerodha`), Intraday and Scalp, each with its own address.
2. **Swing keeps the futures rule.** Options on the same signals did no better and their result is far less
   certain. The page says so.
3. **Intraday and Scalp suggest nothing and say why.** An empty tab with a reason is more use than a rule
   that is known to lose.
4. Everything stays on paper. Nothing here can place an order.

## Alternatives considered
- **Follow the option swing on paper beside the futures.** Without the Rs 500 Kite plan its prices would be
  estimates, and the record would test the estimate rather than the trade. Worth doing once Kite is connected.
- **The trend-side option, the best real result.** Most of its gain came from 2018, its range includes a loss,
  and the estimates since 2024 disagree with each other. It is a lead, not a rule.
- **Selling options.** Small steady gains against rare very large losses; not tested.
- **Hide the two empty types.** Naveen asked for all three, and the reason would be lost.

## Consequences
- A rule that passes a test later gets its suggestions on a tab that already exists.
- The stored suggestions have no trade type yet, because all of them are swing. The first rule of another type
  adds a column.
