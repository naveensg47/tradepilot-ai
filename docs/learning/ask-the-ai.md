# Learning note: asking the AI about a chart (ADR-0125)

## Concepts
- **Grounding**: the model knows nothing about your market right now. We send it the facts with each
  question and tell it to use only those. "Could not be read" is a fact too; leaving it out invites
  a guess.
- **Conversation without memory**: the API keeps nothing between calls. A follow-up works because we
  send the last questions and answers again. Old facts are not sent, so old prices cannot mislead.
- **A budget inside a budget**: the allowance protects the market reads from the questions, the daily
  cap protects your wallet from both.
- **Prompt injection**: headlines are written by strangers. They are cleaned to one line, labelled as
  untrusted, and the model has no tools, so the worst a bad headline can do is a poor answer.

## Patterns
- **Port and adapter**: `ChartAnswerer` is the port, `ClaudeChartAnswerer` the adapter. The service is
  tested without the network.
- **Dependency inversion**: the signal module needs open trades but must not depend on the module that
  sends orders. It defines `OpenTradeFacts`; `ManagedTradeFacts` in execution implements it.
- **Try-lock**: a second question while one runs is refused at once instead of queued and paid.

## Explore
1. Read `ChartFactsTest.tellsThePlanDrawnOnTheChart` to see what the AI is told.
2. Ask "why?" twice and look at `SELECT question, ai_input_tokens, cost_usd FROM chart_question`.
3. Set `TRADEPILOT_ASK_AI_DOLLARS=0` in `.env` and see how the box says no.
