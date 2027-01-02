# News while a market is closed (ADR-0212)

## What changed
Home says what is due in the next 2 hours, which big stories broke, and what they did while a market was shut. The
Zerodha home also says where Nifty and Sensex are likely to open. The AI now hears about the big stories too.

## How it works
```
NewsService reads the feeds every 10 minutes
  -> NewsStories: which word do most publishers share? -> the big stories -> AI reads and Home

Home asks GET /api/v1/market/closed-news?markets=NIFTY50,SENSEX
  -> ClosedMarketNews
     -> ClosedMarketSource (IndexesClosed, GoldClosed): is it shut, since when, until when?
     -> WorldPrices: how far did US futures, oil, the gold token and Bitcoin move since?
     -> expected opening = move of US futures x 0.32
```

## Concepts
- **Ports and the Strategy pattern.** `context` must not know Indian holidays or gold's hours. It asks every
  `ClosedMarketSource` bean, and each module answers for its own markets.
- **A shut market's price is stale.** It looks like a fact but leaves out everything since. The card marks it.
- **Say nothing when you do not know.** Gold missed the pass mark, so the card shows its move and no forecast.
- **Count before you ask an AI.** Many publishers on one subject is a good sign of a big story, costs nothing and
  gives the same answer every time.

## How to explore
- `NewsStoriesTest` finds the Iran story among mixed headlines.
- `ClosedMarketNewsTest` shows Saturday (too early) against Monday morning (an answer).
