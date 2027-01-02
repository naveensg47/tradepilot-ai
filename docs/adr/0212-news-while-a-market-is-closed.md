# ADR-0212: News now on Home: due soon, big stories, and where a shut market may open

**Status:** Accepted (2027-01-03). Adds to ADR-0028 (headlines), ADR-0120 (gold's weekend) and ADR-0167 (calendar).

## Context
On Saturday 2 January 2027 the US and Israel struck Iran while gold's world market and the Indian exchanges were shut.
Naveen asked for three things on Home: news of the next 2 hours, news that broke while a market was closed, and
whether it could move the next opening.

The app could not answer. It only knew scheduled US news, it matched headlines by words like "gold" or "bitcoin", and it
forgot them after 12 hours, so the AI would not have known on Monday about a war that started on Saturday.

**Can an opening be foreseen from markets that kept trading?** Two years of hourly prices; the first half chose the
numbers, the second half judged them. The pass mark, written down first: the right side at least 65% of the time.

| Opening | From | Right side, second half | |
| --- | --- | --- | --- |
| Nifty 50, expected at least 0.3% away | US share futures since the close, a third of their move | 41 of 50 | passes |
| Sensex, same | same | 37 of 48 | passes |
| Nifty and Sensex | Bitcoin alone | 10 of 17, 13 of 17 | too few |
| Gold after a weekend, at least 0.2% | the gold token's weekend move | 19 of 32 | fails |

Adding oil, gold and Bitcoin to US futures changed little. Most judged openings were ordinary nights, few were weekends.

## Decision
1. **Big stories by counting.** A new feed brings market news with words such as war, attack or tariffs, three days back.
   The word most publishers share names the story; at least four publishers make it big.
2. **Every AI read gets the two biggest stories** of the last four days among its headlines.
3. **"News now" on both Homes**: US news due in the next 2 hours, the big stories since the last close, and each shut
   market with what US futures, oil, the gold token and Bitcoin did since.
4. **A likely opening only for Nifty and Sensex**, and only while US futures trade. Before that the card says when
   they start, because a price from Friday does not know Saturday's news.
5. No trade reads the card.

## Alternatives considered
- **Asking the AI what the news means.** Costs money for every look and cannot be checked on past prices.
- **A likely opening for gold.** Missed the pass mark, so only the token's move is shown.
- **A list of past war weekends.** Nifty opened lower after all four since 2023, but four cases prove nothing.
- **Offshore weekend prices of Nifty and oil.** Would answer at the weekend already, but have hardly any history to test.

## Consequences
- The AI's read changes, so this is merged before the exit test starts on 4 January.
- The story finder can name a big story that does not matter for prices; the moves beside it show whether it did.
- Scheduled Indian news is not in the calendar.
- No migration, no extra AI calls. `tradepilot.context.world-prices.enabled=false` switches the prices off.
