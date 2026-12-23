import type { LevelCall, ReadyTrade } from '../api/insightsTypes'

/**
 * Ready-made questions for the "Ask the AI" box (ADR-0125), made from what the chart shows now, so
 * a tap is enough for the usual ones.
 *
 * @param hasTrade whether a trade is open on this chart
 * @param trade the waiting trade nearest to the price, if any
 * @param calls the open level calls drawn on the chart
 * @param format writes a price the way the chart does
 * @returns at most three questions, the most useful first
 */
export function suggestedQuestions(
  hasTrade: boolean,
  trade: ReadyTrade | undefined,
  calls: readonly LevelCall[],
  format: (price: string) => string,
): string[] {
  const questions: string[] = []
  if (hasTrade) questions.push('Is my open trade still a good idea?')
  if (trade) questions.push(`Why wait for ${format(trade.triggerPrice)}?`)
  const call = calls[0]
  if (call) {
    questions.push(
      call.expect === 'BREAK'
        ? `What if ${format(call.level)} holds?`
        : `What if ${format(call.level)} breaks?`,
    )
  }
  questions.push('What would prove you wrong?', 'What should I watch next?')
  return questions.slice(0, 3)
}

/** How many questions fit today, in words. */
export function questionsLeftLine(left: number): string {
  if (left <= 0) return "Today's money for questions is used up. It starts again at 00:00 UTC."
  return `About ${left} question${left === 1 ? '' : 's'} left today.`
}
