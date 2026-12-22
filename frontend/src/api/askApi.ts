import { getAuthJson, requestJson } from './http'

const QUESTIONS_API = '/api/v1/insights/questions'

/** One question about a chart with the AI's answer (ADR-0125). */
export interface AskedQuestion {
  askedAt: string
  /** The market's price when asked, a decimal string, or null when unknown. */
  price: string | null
  question: string
  answer: string
  /** The price or event that would change the AI's view, or null. */
  changesMind: string | null
}

/** What the "Ask the AI" box needs. */
export interface AskState {
  enabled: boolean
  /** About how many more questions fit in today's money. */
  questionsLeft: number
  /** Longest question in characters. */
  maxLength: number
  /** The last day's questions, oldest first. */
  conversation: AskedQuestion[]
}

/**
 * The conversation about one instrument's chart.
 *
 * @param symbol instrument
 */
export function fetchQuestions(symbol: string): Promise<AskState> {
  return getAuthJson<AskState>(`${QUESTIONS_API}?symbol=${encodeURIComponent(symbol)}`)
}

/**
 * Asks the AI about one chart; each question costs one AI call.
 *
 * @param symbol instrument
 * @param question what to ask
 */
export function askQuestion(symbol: string, question: string): Promise<AskedQuestion> {
  return requestJson<AskedQuestion>(QUESTIONS_API, {
    method: 'POST',
    auth: true,
    body: { symbol, question, timeZone: Intl.DateTimeFormat().resolvedOptions().timeZone },
  })
}
