# What past news did (ADR-0167)

## The question
"Does this news move the market, and how far?" It can be answered with counting, no AI needed: take
every past release, look at the price just before, and see how far it went in the next hour.

## Concepts
- **A baseline.** Bitcoin moves about 0.8% in the hour after 10:00 New York on any day. The 0.96%
  after the ISM factory survey looks big until it is put next to that. Every number is compared with
  the same hour on days without news.
- **Median, not average.** One crash would lift an average for years. The median is the middle
  release: half moved more, half less. The "one in five" number shows the wild side.
- **Percent to store, points to show.** 1% of bitcoin was 700 points in one year and 1,100 in
  another. Percent makes years comparable; points at today's price are what a trader needs.
- **Two things at once.** Jobless claims come out every Thursday at the same minute as other news.
  Counted together they would borrow the bigger one's move, so they only count alone.
- **A stand-in, checked.** Delta's gold prices do not go back three years, so a gold-backed token was
  used. It was compared with a gold futures contract where both exist before it was trusted.

## Where to look
```
tools/news-impact/measure.py      prices + release times -> two CSV files
context.impact.NewsKind           which kind of news a calendar title is
context.impact.NewsImpactService  reads the files, sums up each kind
context.alerts.WeekCalendarStore  this week's file -> economic_event, HIGH only for big movers
components/NewsPart.tsx           the News tab
```

## Try it
- Open `/api/v1/calendar/impact` and find the largest move after a jobs report.
- Change `BIG_HOUR` in `ImpactLevel` to 1.3 and run `NewsImpactServiceTest`: which news would pause
  trading then?
