# ADR-0131: A live dollar price for the AI, and no trade that chases the dollar

**Status:** Accepted (2026-12-24; extends ADR-0047)

## Context
The idea was a trigger: when the US dollar moves sharply, get a gold trade ready in the opposite
direction, because gold was thought to follow a minute or two later. Two things were checked first.

**Is the dollar feed fast enough?** No. The app reads the dollar index (`DX-Y.NYB`) from Yahoo every
5 minutes, and Yahoo's own list of exchange delays gives ICE Futures US (`.NYB`) as 30 minutes late.
The same list gives currencies (`=X`) as real-time; one read of `EURUSD=X` was 17 seconds old. The AI
was told "in the last hour" without being told the price was old.

**Does gold follow later?** Not in the prices tested: 16 trading days in December 2026, one-minute
candles, euro/dollar (Dukascopy) against Delta's XAUTUSD.

| Gold's minute compared with the euro's | Correlation |
| --- | --- |
| Same minute | +0.33 |
| One minute later | +0.03 |
| Two minutes later | 0.00 |

After a euro move of 0.03% or more in two minutes (245 times), gold had already moved $1.98 an ounce
the expected way. Entering at the next minute's open made -$0.09 (± 0.18) after 2 minutes and
$0.00 (± 0.54) after 15, before a round-trip fee of about $0.85. The dollar index gave the same
picture over 11 days.

**What this does not settle:** big moves are rare. The 59 moves of 0.05% or more in two minutes made
+$1.24 (± 0.65) after 5 minutes when entered at the next minute's open, but only +$0.55 (± 0.74) one
minute later. That may be luck, and several sizes and holding times were tried. The data source
limited downloads, so a longer test is still to do.

## Decision
1. **No dollar trigger.** Nothing is armed or traded because the dollar moved.
2. **Add live euro/dollar** to the macro drivers, next to the dollar index. The euro is the largest
   part of the index (about 58%), so it shows what the dollar is doing now.
3. **Say how old a price is.** A macro price 10 or more minutes old carries its age in the AI's line:
   `price 31 min old`.

## Alternatives
- **Build the trigger anyway, as practice:** possible, but the test gives little reason to expect a
  profit, and a paid or streaming feed would be needed to act within seconds.
- **Replace the dollar index with euro/dollar:** simpler, but a move in the euro alone would look like
  a move in the dollar. Both lines together tell them apart.
- **Read Yahoo more often:** it already refuses some requests, and the AI reads every 15 minutes.

## Consequences
- One more request to Yahoo every 5 minutes; if it fails, the last value stays, now with its age.
- The AI's read grows by one line. No migration, no new setting, no change to how trades are placed.
- To look at the trigger again: a year or more of minute prices, big moves only, with the entry rule
  fixed before the test.
