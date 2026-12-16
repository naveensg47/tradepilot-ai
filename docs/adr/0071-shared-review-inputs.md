# ADR-0071: The trader's private inputs reach the AI only from the exchange owner

**Status:** Accepted (2026-12-16). Proposed by ChatGPT (Sprint 01 A10, PR #110); reviewed and
corrected by Claude. Naveen decided: keep his thumbs, notes and what-if findings in the nightly
review, used only for his account.

## Context
The nightly review (ADR-0043) is one per day and its lessons feed every later AI read. It reads
the trader's thumbs and notes on AI calls (ADR-0046), journal notes on trades (ADR-0056) and the
what-if findings (ADR-0058). With more than one account, one account's private notes could appear
in a review, a morning report or an AI read that another account sees.

The first version of #110 removed those inputs from the review entirely and hid every older
review behind a new column (Flyway V40). That would have stopped the daily learning loop that
Naveen relies on.

## Decision
1. **Keep the inputs, owner only.** The review reads the exchange owner's journal notes (filtered by
   `trade_note.user_id`), the thumbs and notes on AI calls, and the what-if findings. Since
   ADR-0068 only the owner can place exchange trades, so trades, and the what-if findings drawn
   from them, are the owner's. With no owner configured the review uses calls and outcomes only.
2. **Only the owner gives call feedback and sees the review.** `/api/v1/insights/calls/**/feedback`
   and `/api/v1/insights/daily-review/**` answer 403 for any other account. Telegram already goes
   to the one owner chat.
3. **No migration.** Older reviews are the owner's own and stay visible to the owner. V40 is
   **burned** (never reuse it).

## Alternatives considered
- **Drop private inputs from the review** (first version of #110): no leak, but it reverses
  ADR-0046, ADR-0056 and ADR-0058 and the daily learning loop. Rejected by Naveen.
- **One review per account:** the clean multi-user answer, but it multiplies AI cost within the
  $5/day cap. Deferred until a second trader exists.

## Consequences
- Non-owner accounts see no morning report and cannot rate calls.
- AI reads still use the latest lessons for every account; those lessons may reflect the owner's
  notes. This is acceptable while one trader drives the AI.
