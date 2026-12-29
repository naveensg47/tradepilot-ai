# ADR-0045: A stronger AI model only at key moments (news and breakouts)

**Status:** Accepted (2026-12-11; share now 20% of $10 and cached, ADR-0128; extends ADR-0025 cost guard and ADR-0037/0039 reads)

## Context
Every read uses `claude-opus-5-5` at medium effort ($4 / $20 per million tokens, about 4 cents a
read) inside a $5 daily cap. Most reads are quiet: the market drifts and the answer is "wait".
A few reads matter far more: just before or after a scheduled high-impact event (Fed, CPI, jobs)
and on breakouts, when gold moves 10-20 points in minutes. Naveen asked for a stronger model only
around those moments, within the $5 cap.

## Decision
1. **Key moments** (`KeyMoment`, pure): a high-impact calendar event within 30 minutes before or
   after the read (`news-window`); a code candidate of type BREAKOUT; or a last candle at least 1.5
   average ranges tall (`big-candle-atr`). Fresh headlines alone do not count: they arrive all
   day and would make every read "key".
2. **Model.** Key moments go to `claude-fable-5-2` (Anthropic's most capable widely released
   model; $8 / $40 per million tokens) at effort `high`, max 16,000 tokens, 180 s timeout (it can
   think longer). Its thinking is always on; only effort is set. Server-side refusal fallbacks stay
   on. Routine reads stay on the usual model. Config: `tradepilot.analysis.ai.strong.*`;
   `TRADEPILOT_AI_STRONG_MODEL` overrides the id, `enabled: false` switches it off.
3. **Same cap, own share.** `DailyAiBudget` prices each answer by the model that gave it, and the
   stronger model may use at most `max-share` (40%, $2 of $5) of the day; routine reads always keep
   the rest. Past its share a key moment is read by the usual model. The share survives a restart:
   `AiSpendHistory.usedSinceByModel` sums the stored tokens per model.
4. **Never lose a read.** If the stronger model fails (error, refusal, invalid answer), the same
   read is asked of the usual model at once.
5. The model that answered is stored on each decision (`ai_model`), so the scorecard and nightly
   review can compare both later.

## Alternatives
- **Usual model at higher effort for key moments**: cheaper and keeps one cache namespace; a fair
  first step, but Naveen asked for a stronger model, and the share cap bounds its cost. Effort per
  tier is configurable, so this stays a one-line change if the scorecard shows no gain.
- **Stronger model for everything**: about twice the cost per read, so the $5 cap would halve the
  number of reads, exactly where fast scalps need them.
- **Cheaper model for routine reads** (Sonnet / Haiku): a cost cut Naveen did not ask for; it can
  be tried later against the scorecard.

## Consequences
- Roughly 10-15 strong reads a day fit in $2 at about 15-20 cents each; quiet days spend nothing extra.
- Two HTTP clients (different timeouts); same key.
- The stronger model needs the organization's standard 30-day data retention; if the account
  refuses it, rule 4 keeps reads flowing on the usual model.
