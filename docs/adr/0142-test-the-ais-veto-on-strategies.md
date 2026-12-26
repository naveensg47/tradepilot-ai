# ADR-0142: Test whether the AI's veto on strategy trades helps

**Status:** Accepted (2026-12-26; builds on ADR-0136, ADR-0137 and ADR-0141)

## Context
A strategy in use trades only when the AI agrees with its signal (ADR-0136). The past test found the
AI's own chart reading to be about as good as a guess. If its verdict on strategies is no better,
the veto throws away good and bad trades alike, and with few signals a week that is expensive.

## Decision
"Test the AI" can also ask about past signals of strategies.

- **Which signals.** Those of the strategies in use first, then those of other strategies the newest
  searches found promising or better, because the few in use give too few signals to judge. At least
  four hours lie between two signals of one market, so one price move does not count many times.
- **The same question as live.** `StrategyCandidate` words the signal for both live trading and the
  test. The AI also gets the past funding and other markets of ADR-0141.
- **The same rule as live.** `SetupEvaluator.veto` decides from the answer whether the trade would
  have been taken: same direction and enough conviction.
- **The result.** The average of the trades it agreed with against the average of those it turned
  down, after costs. It is called better or worse only at 2.6 standard errors, and not at all below
  20 of each.
- **Nothing live changes.** Whether the veto stays is a separate decision after a result.

What each trade made comes from the same replay as the daily health check (`StrategyReplay`), which
costs nothing. Only the AI's verdicts cost money, inside the same daily limit.

Storage: `ai_test_answer.signal` (V77) keeps the strategy and the trade's result with the question.
These answers never enter the scores of the AI's own reads.

## Limits
- The strategies were chosen partly on these months, so their average result looks too good. The
  comparison between agreed and turned-down trades does not suffer from that.
- Signals of similar strategies in the same week are related, so the real uncertainty is somewhat
  larger than the margin shown.
- News and the order book are missing. Live, they could make the veto better than this test shows.
- The live check against the bigger charts is not applied, so the AI also judges signals that live
  trading would have dropped before asking.

## Alternatives considered
- **Drop the veto now.** The evidence is about the AI's own reads, not about confirming a signal.
- **Count live decisions instead.** Honest, but a few signals a week would take many months.
