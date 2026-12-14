# Trade journal notes (ADR-0056, Phase 5)

## What changed
On the Trades page every trade has a **Note** button. Write what you saw ("stopped by the CPI
spike") and add tags (`news`, `late-entry`). The nightly review at 06:30 IST reads the day's notes
and turns them into lessons the AI sees on every read after that.

## Flow
```
PUT /api/v1/journal/trades/42/note {note, tags}
  TradeNoteService.save   ownsTrade? → clean tags → trade_note (upsert, or delete when empty)

DailyReviewJob 06:30 IST
  DailyReviewService.review(day)
    ReviewFacts.facts(...)                       calls, skips, thumbs feedback
    + ReviewFacts.journal(TraderTradeNotes.linesBetween(dayStart, now))
    → ReviewWriter (one AI call) → lessons → every next AI read (RecentCalls)
```

## Concepts
- **Ports and adapters across modules.** `signal.review` defines `TraderTradeNotes` (what it needs)
  and reads it with its own small query, so `signal` does not depend on `journal`.
- **Upsert** (`INSERT ... ON CONFLICT DO UPDATE`) keeps "one note per trade" in one statement.
- **PostgreSQL arrays** (`TEXT[]`) store tags without a second table.

## Explore
- `JournalFlowIT` writes a note over HTTP and checks the review reads it.
- Write a note, then call `POST /api/v1/insights/daily-review/run` and read the lessons.
