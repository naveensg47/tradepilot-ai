# ADR-0204: The worst-day test

**Status:** Accepted (2027-01-01; an idea of Claude's, built under Naveen's standing go-ahead for new ideas).

## Context
An average hides what hurts. Before real money is used, the trader should see what the strategies would have done on
the days the market moved most. Those days are old: the replay of ADR-0200 offers the last month, and the free feed
forgets an index's minutes after about 30 days.

## Decision
1. **A third view on "Trade a past day": Hardest days.** Per market the days with the widest way from low to high, the
   day before's last price included. Each is replayed for free and can be watched in the player.
2. **Bitcoin and gold: the last year, six days.** Measured from hourly candles cut at midnight in India, because the
   exchange's daily candles start at 5:30 there. An old day gets its own load of prices, from 71 days before it to 45
   days after, so a year is never in memory at once.
3. **Results as a share of the account.** A trade counts at the risk per trade that live trading would use (the lower of
   the user's limit and the app's cap). Once closed trades have lost the daily limit, later ones do not count.
   Indexes show rupees for one lot, as everywhere else.
4. **Nifty: eight real days from 2018 to 2020 come with the app** (about 360 kB), March 2020 among them. Source: Zenodo
   record 10899828, public domain (CC0). `backend/modules/indexes/tools/index-archive.py` makes the files. The four
   widest days of the last weeks are listed too.
5. **A halt is a gap, not a price.** On 13 and 23 March 2020 trading stopped for 45 minutes. Nothing opens or closes in
   it, and a stop fills at the first price afterwards.

## Alternatives considered
- **Invented crashes ("minus 10% at 11:00").** Every shape can be drawn, so the result says what the author wants.
- **Real option prices of 2020.** They exist in the same record (312 MB), but would need a second engine.
- **Minutes of Sensex for the same days.** No free source. The two indexes move almost alike.
- **Add all trades up, whatever the daily limit.** That shows losses live trading would have prevented.

## Consequences
- India VIX has no minutes for the old days, so it stays at its opening value. In a crash options moved more than
  the replay shows. The page says so.
- Old index days use the built-in rules, today's lot size and today's expiry weekday. A strategy the user adopted needs
  candles that the archive does not have.
- Every day starts without an open trade. A swing that was open the evening before is not in the result.
- First look: the widest days were not the worst ones. Nifty's rules lost most on 6 February 2018 (about 27,000
  rupees), a day that turned around, and made money on 12 and 16 March 2020. A turn hurts them more than a crash.
  Eight days prove nothing, and the rules were chosen with these years.
