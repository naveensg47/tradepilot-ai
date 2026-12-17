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

## Amendment 1 (2026-12-16): each review records whose inputs taught it (IR-02, Flyway V43)

**Problem.** The review reads only the exchange owner's private inputs, but the stored review did
not say whose. If the owner were replaced (`tradepilot.trading.exchange-owner-id`), the old
owner's lessons would keep steering the AI, and the new owner would see the old owner's morning
reports on Insights, `/debrief` and Telegram.

**Decision.**
- `daily_review.owner_inputs` and `inputs_from` (V43): the service stamps each review with the
  owner whose inputs it read, or "no private inputs" when no owner is set.
- `DailyReview.visibleTo(owner)`: a review is used only when no private inputs taught it, or the
  current owner did. `JdbcDailyReviewRepository.find/latest` apply this in SQL, so the AI's
  reads, the next night's "earlier lessons", the review API, `/debrief` and the Telegram review
  feed (`JdbcAlertFeed`) all follow one rule. `latest` returns the newest usable review.
- Rows from before V43 are "owner inputs, owner unknown": kept, not used. At start-up
  `LegacyReviewClaim` stamps them with the current owner once (default on, since this app has had
  one owner); `tradepilot.review.claim-legacy=false` (`TRADEPILOT_REVIEW_CLAIM_LEGACY`) keeps them
  hidden when the owner has changed. Stamped rows are never moved later. Nothing is deleted.

**Alternatives.** Deleting reviews on an owner change (loses the audit trail, irreversible);
hiding all old reviews with no claim (safe, but Naveen loses his lesson history for no reason in a
one-owner app). Evidence: `DailyReviewProvenanceTest` 4/4, `ReviewProvenanceIT` (real PostgreSQL,
legacy row, other owner, claim), `SprintMigrationIT` (V36 data kept through V43).
