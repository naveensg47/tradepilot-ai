# ADR-0128: The AI's reads last all day

**Status:** Accepted (2026-12-23; replaces the open reserve of ADR-0053 rule 7, extends ADR-0025,
ADR-0045 and ADR-0059)

## Context
On 2026-12-23 the AI's regular market reads stopped at 20:00 IST and gold and Bitcoin then rose
without a scheduled read. The stored token counts confirm the cause: at 14:30:26 UTC the day's spend
passed **$4.505**, just over the 90% ($4.50) of the $5 cap that the AI's own reads may use. Later
answers were code setups only, up to $4.66. The Mac had also slept for almost seven hours that day,
so a full day awake would have stopped much earlier. 2026-12-22 ended the same way ($4.71).

What the money went on, 2026-12-23:

| | Calls | Average | Total |
| --- | --- | --- | --- |
| Usual model, instructions cached | 48 | $0.052 | $2.51 |
| Usual model, writing the cache | 3 | $0.115 | $0.34 |
| Stronger model, nothing cached | 8 | $0.223 | $1.78 |
| A chart question | 1 | $0.028 | $0.03 |

The fixed instructions have grown from about 2,300 to about 8,000 tokens since ADR-0059, so each
stronger-model call paid about $0.065 just to resend them. A full day awake has 133 scheduled reads
(gold 109, Bitcoin 24), about $6.90, plus roughly 1.5 to 2.5 extra reads an hour (big candles, code
setups) and the stronger model: **about $9 to $11**.

## Decision
1. **Cache the instructions on the stronger model too**, for an hour, at its own cache-read price
   (`cache.strong-read-multiple: 0.025`). ADR-0059 left it out because its calls looked rare; in the
   stored data they come in clusters. On 2026-12-23 every one came within an hour of the one before:
   one write and seven reads would have cost about $0.14 instead of $0.52.
2. **Pace the reads** (`ReadPace`). Before a scheduled read, code works out what the reads still
   ahead until 00:00 UTC would cost and takes the fastest pace the money left can keep up: as
   configured; quiet hours at half pace; everything at half pace; at slowest, quiet hours at a
   quarter and the opens at half pace. Quiet hours give way first, so the $1-per-open reserve
   (`open-reserve-dollars`) is gone. An extra read after a big candle, an opening bell or news is
   made only while the slowest pace is still paid for.
3. **Raise the cap to $10 a day** (`TRADEPILOT_AI_DOLLARS_PER_DAY`), as Naveen allowed on 2026-12-23
   if the savings were not enough. They are not: rule 1 saves cents, not half the bill. The stronger
   model's share goes from 40% to 20%, so it stays at $2.

## Alternatives
- **Only raise the cap:** a busy day would still end in silence, just later.
- **Only pace, stay at $5:** the reads would last, but mostly at 30 to 60 minutes apart.
- **$12 or more:** keeps 15 minutes even on the busiest days; can be set in `.env` if wanted.
- **A cheaper model or lower effort for quiet reads:** about half the price, but it changes how good
  the reads are. It needs a comparison on the scorecard first, and Naveen's yes.
- **Shorter candle timestamps in the prompt:** about 2% off a read; not worth a prompt change now.

## Consequences
- $10 is a limit, not a target: a day with the computer asleep, or a quiet one, costs less. At the
  limit every weekday it is about $220 a month, so the Console spend limit and credit must allow it.
- On the busiest days quiet-hour reads go to 30 minutes, at worst hourly. The log says so once per
  change: `AI's own reads now at pace QUIET_HALF`.
- Code setups are still judged up to the full cap, so a day full of them can still slow the reads
  to the slowest pace, and in an extreme case use the money up.
- The cost of a day is an estimate from two days of data; recheck after a full day awake.
