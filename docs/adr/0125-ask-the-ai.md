# ADR-0125: Ask the AI about the plan on the chart

**Status:** Accepted (2026-12-22; idea of 2026-12-14, Naveen: "complete both in a go")

## Context
The chart draws the AI's plan (ADR-0124) with a line of reason for each part. The trader could read
it but not question it: why wait for this price, what if the level breaks, is my open trade still
good? The answers exist in what the AI was told and wrote, spread over several cards.

All AI use shares one cap of $5 a day (ADR-0025), and the 15-minute market reads need most of it.

## Decision
1. **A box under the plan** on every instrument chart: up to three ready-made questions built from
   what the chart shows, and a free one (300 characters). Answers are short, in plain words, and end
   with what would change the AI's mind.
2. **Same facts as the reads.** `ChartFacts` (signal.ask) writes down the plan on the chart (last
   read, level calls, waiting trades), the trader's open trades and the market now. A part that
   cannot be read is named as missing, so the AI says it does not know instead of guessing.
3. **One small AI call per question**, on the model of the reads at low effort, at most 3,000 output
   tokens. The last three questions of the past hour go along, without their old facts.
4. **An allowance inside the cap.** Questions may cost $0.50 per UTC day
   (`tradepilot.signal.ask.max-dollars-per-day`), and each call must also fit in the $5. The box
   shows about how many questions are left. One question runs at a time, so a double tap pays once.
5. **It only explains.** No answer reaches the autopilot, and the AI has no way to act from here.
6. **Stored** in `chart_question` (V70) with tokens and cost. Both limits survive a restart.
7. **Exchange owner only**, because answers tell about open trades and spend the owner's key.

## Alternatives considered
- **No separate allowance.** A long conversation could leave the autopilot without reads for the rest
  of the day.
- **A fixed number of questions.** Easier to explain, but a long question costs more than a short one;
  the rule is about money, so the limit is too. The screen still shows a number of questions.
- **Answers from stored text, without an AI call.** Free, but it cannot answer "what if".
- **Letting the answer change the plan.** A trader arguing with the AI is the emotional trading the
  autopilot is there to prevent. Thumbs and notes (ADR-0046) remain the way to teach it.
- **Streaming the answer.** Answers are a few sentences; not worth a second kind of request.

## Consequences
- About $0.03 per question (estimate: about 5,000 tokens in and 400 out), so roughly 16 a day. The
  last question may pass the allowance by its own cost, never the $5 cap.
- On days when the reads use nearly the whole cap, questions take up to $0.50 from them.
- The AI explains a plan it wrote earlier with the facts of now. The prompt tells it to say so when
  they disagree, not to defend the plan.
- Open trades on the testnet are given with their gap to the real market (ADR-0113).
