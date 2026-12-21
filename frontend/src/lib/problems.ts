import { ApiError } from '../api/http'

/**
 * Plain wording for failed settings calls (R18, U12: "credential error vs outage"). A refused key
 * and an outage need different actions from the trader (fix the key vs wait and try again), so
 * they are never shown with the same words.
 */

/** What kind of problem a failed call was. */
export type ProblemKind = 'CREDENTIAL' | 'OUTAGE' | 'SETUP' | 'OTHER'

/** A problem to show: a short title, one sentence and its kind. */
export interface Problem {
  kind: ProblemKind
  title: string
  text: string
}

/**
 * Explains a failed exchange key call.
 *
 * @param error what the call threw
 */
export function keyProblem(error: unknown): Problem {
  const status = error instanceof ApiError ? error.status : 0
  const detail = error instanceof ApiError ? error.detail : null
  if (status === 0 || status >= 500) {
    return {
      kind: 'OUTAGE',
      title: 'TradePilot could not be reached',
      text: 'This is a connection problem, not a problem with your key. Nothing was changed; try again in a minute.',
    }
  }
  if (status === 409) {
    return {
      kind: 'SETUP',
      title: 'Not possible on this server yet',
      text: detail ?? 'The server is not set up to save keys.',
    }
  }
  if (status === 400) {
    return {
      kind: 'CREDENTIAL',
      title: 'Problem with the key',
      text: detail ?? 'Delta did not accept this key. Check both parts and try again.',
    }
  }
  return { kind: 'OTHER', title: 'Something went wrong', text: detail ?? 'Try again.' }
}

/**
 * Explains a failed Telegram test message.
 *
 * @param error what the call threw
 */
export function alertTestProblem(error: unknown): Problem {
  const status = error instanceof ApiError ? error.status : 0
  const detail = error instanceof ApiError ? error.detail : null
  if (status === 0) {
    return {
      kind: 'OUTAGE',
      title: 'TradePilot could not be reached',
      text: 'A connection problem on this side; nothing was sent. Try again in a minute.',
    }
  }
  if (status === 409) {
    return {
      kind: 'SETUP',
      title: 'Telegram is not set up',
      text: detail ?? 'Add the bot token and chat id to .env and restart.',
    }
  }
  if (status === 502) {
    return {
      kind: 'CREDENTIAL',
      title: 'Telegram did not take the message',
      text:
        (detail ? detail + ' ' : '') +
        'Check the bot token and chat id, and that you pressed Start in the bot.',
    }
  }
  return {
    kind: 'OTHER',
    title: 'The test message could not be sent',
    text: detail ?? 'Try again.',
  }
}
